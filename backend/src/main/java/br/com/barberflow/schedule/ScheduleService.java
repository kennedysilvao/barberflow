package br.com.barberflow.schedule;

import br.com.barberflow.audit.AuditService;
import br.com.barberflow.barber.BarberCreatedEvent;
import br.com.barberflow.barber.BarberService;
import br.com.barberflow.shared.error.ApiException;
import br.com.barberflow.shared.tenancy.TenantContext;
import br.com.barberflow.tenant.TenantService;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Horário de funcionamento da barbearia, jornada semanal dos barbeiros
 * (com intervalos) e folgas. Horários semanais são "hora local" da barbearia;
 * folgas são gravadas como instantes, convertidas pelo fuso da barbearia.
 */
@Service
public class ScheduleService {

    /** Folga com o período expresso na hora local da barbearia. */
    public record TimeOffView(UUID id, LocalDateTime startsAt, LocalDateTime endsAt, String reason) {}

    private static final Duration MAX_TIME_OFF = Duration.ofDays(366);

    private final BusinessHourRepository businessHours;
    private final BarberWorkingHourRepository workingHours;
    private final BarberBreakRepository breaks;
    private final BarberTimeOffRepository timeOff;
    private final BarberService barbers;
    private final TenantService tenants;
    private final AuditService audit;
    private final Clock clock;

    public ScheduleService(BusinessHourRepository businessHours, BarberWorkingHourRepository workingHours,
                           BarberBreakRepository breaks, BarberTimeOffRepository timeOff, BarberService barbers,
                           TenantService tenants, AuditService audit, Clock clock) {
        this.businessHours = businessHours;
        this.workingHours = workingHours;
        this.breaks = breaks;
        this.timeOff = timeOff;
        this.barbers = barbers;
        this.tenants = tenants;
        this.audit = audit;
        this.clock = clock;
    }

    // ---------------------------------------------------------------- funcionamento

    @Transactional(readOnly = true)
    public List<DaySchedule> businessHours() {
        return businessHours.findAllByOrderByWeekdayAsc().stream()
                .map(h -> new DaySchedule(h.getWeekday(), h.hours(), List.of()))
                .toList();
    }

    /** Substitui a grade inteira: dias ausentes passam a ser "fechado". */
    @Transactional
    public List<DaySchedule> replaceBusinessHours(List<DaySchedule> days) {
        List<DaySchedule> valid = WeeklySchedules.validate(days, false);
        businessHours.deleteAll(businessHours.findAll());
        businessHours.flush();
        valid.forEach(d -> businessHours.save(new BusinessHour(d.weekday(), d.hours())));
        audit.record("BUSINESS_HOURS_UPDATED", "tenant", TenantContext.requireTenantId(), Map.of("openDays", valid.size()));
        return valid;
    }

    // ---------------------------------------------------------------- jornada do barbeiro

    @Transactional(readOnly = true)
    public List<DaySchedule> barberSchedule(UUID barberId) {
        barbers.require(barberId);
        Map<DayOfWeek, List<TimeRange>> breaksByDay = breaks.findAllByBarberId(barberId).stream()
                .collect(Collectors.groupingBy(BarberBreak::getWeekday,
                        Collectors.mapping(BarberBreak::range, Collectors.toList())));
        return workingHours.findAllByBarberId(barberId).stream()
                .sorted(Comparator.comparing(BarberWorkingHour::getWeekday))
                .map(w -> new DaySchedule(w.getWeekday(), w.hours(),
                        breaksByDay.getOrDefault(w.getWeekday(), List.of()).stream()
                                .sorted(Comparator.comparing(TimeRange::start)).toList()))
                .toList();
    }

    /** Substitui a jornada semanal inteira do barbeiro: dias ausentes são folga fixa. */
    @Transactional
    public List<DaySchedule> replaceBarberSchedule(UUID barberId, List<DaySchedule> days) {
        barbers.require(barberId);
        List<DaySchedule> valid = WeeklySchedules.validate(days, true);
        writeBarberSchedule(barberId, valid);
        audit.record("BARBER_SCHEDULE_UPDATED", "barber", barberId, Map.of("workDays", valid.size()));
        return valid;
    }

    /** Barbeiro novo começa com a jornada igual ao horário de funcionamento. */
    @EventListener
    public void onBarberCreated(BarberCreatedEvent event) {
        List<DaySchedule> initial = businessHours();
        if (!initial.isEmpty()) {
            writeBarberSchedule(event.barberId(), initial);
        }
    }

    private void writeBarberSchedule(UUID barberId, List<DaySchedule> days) {
        breaks.deleteAll(breaks.findAllByBarberId(barberId));
        workingHours.deleteAll(workingHours.findAllByBarberId(barberId));
        workingHours.flush(); // remove antes de inserir (unicidade barbeiro + dia)
        for (DaySchedule day : days) {
            workingHours.save(new BarberWorkingHour(barberId, day.weekday(), day.hours()));
            day.breaks().forEach(b -> breaks.save(new BarberBreak(barberId, day.weekday(), b)));
        }
    }

    // ---------------------------------------------------------------- folgas

    /** Folgas em andamento e futuras. */
    @Transactional(readOnly = true)
    public List<TimeOffView> timeOff(UUID barberId) {
        barbers.require(barberId);
        ZoneId zone = tenants.zone();
        return timeOff.findAllByBarberIdAndEndsAtAfterOrderByStartsAtAsc(barberId, clock.instant()).stream()
                .map(t -> view(t, zone)).toList();
    }

    @Transactional
    public TimeOffView addTimeOff(UUID barberId, LocalDateTime startsAt, LocalDateTime endsAt, String reason) {
        barbers.require(barberId);
        ZoneId zone = tenants.zone();
        Instant start = startsAt.atZone(zone).toInstant();
        Instant end = endsAt.atZone(zone).toInstant();
        if (!start.isBefore(end)) {
            throw ApiException.unprocessable("INVALID_TIME_OFF", "O fim da folga deve ser depois do início.");
        }
        if (Duration.between(start, end).compareTo(MAX_TIME_OFF) > 0) {
            throw ApiException.unprocessable("INVALID_TIME_OFF", "Cadastre períodos de até 1 ano.");
        }
        if (!end.isAfter(clock.instant())) {
            throw ApiException.unprocessable("INVALID_TIME_OFF", "O período informado já terminou.");
        }
        BarberTimeOff saved = timeOff.save(new BarberTimeOff(barberId, start, end, reason));
        audit.record("BARBER_TIME_OFF_ADDED", "barber", barberId, null);
        return view(saved, zone);
    }

    @Transactional
    public void removeTimeOff(UUID barberId, UUID timeOffId) {
        barbers.require(barberId);
        BarberTimeOff entry = timeOff.findByIdAndBarberId(timeOffId, barberId)
                .orElseThrow(() -> ApiException.notFound("Folga"));
        timeOff.delete(entry);
        audit.record("BARBER_TIME_OFF_REMOVED", "barber", barberId, null);
    }

    private static TimeOffView view(BarberTimeOff t, ZoneId zone) {
        return new TimeOffView(t.getId(), LocalDateTime.ofInstant(t.getStartsAt(), zone),
                LocalDateTime.ofInstant(t.getEndsAt(), zone), t.getReason());
    }
}
