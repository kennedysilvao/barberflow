package br.com.barberflow.appointment;

import br.com.barberflow.schedule.Interval;
import br.com.barberflow.schedule.ScheduleService;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Disponibilidade dos barbeiros: expediente (funcionamento ∩ jornada − intervalos
 * − folgas) menos os agendamentos que ocupam a agenda.
 */
@Service
public class AvailabilityService {

    /** Horário de início livre e os barbeiros que podem atender nele. */
    public record Slot(LocalTime time, List<UUID> barberIds) {}

    private static final int MINUTES_PER_DAY = 24 * 60;

    private final ScheduleService schedule;
    private final AppointmentRepository appointments;

    public AvailabilityService(ScheduleService schedule, AppointmentRepository appointments) {
        this.schedule = schedule;
        this.appointments = appointments;
    }

    /**
     * Períodos livres de cada barbeiro na data.
     *
     * @param ignoredAppointmentId agendamento desconsiderado (o próprio, ao remarcar), ou nulo
     */
    @Transactional(readOnly = true)
    public Map<UUID, List<Interval>> freeWindows(Collection<UUID> barberIds, LocalDate date, ZoneId zone,
                                                 UUID ignoredAppointmentId) {
        Map<UUID, List<Interval>> working = schedule.workingWindows(barberIds, date, zone);
        if (working.isEmpty()) {
            return Map.of();
        }
        Instant from = date.atStartOfDay(zone).toInstant();
        Instant to = date.plusDays(1).atStartOfDay(zone).toInstant();
        Map<UUID, List<Interval>> busy = appointments
                .findAllByBarberIdInAndStatusInAndStartsAtBeforeAndEndsAtAfter(
                        working.keySet(), AppointmentStatus.OCCUPYING, to, from).stream()
                .filter(a -> !a.getId().equals(ignoredAppointmentId))
                .collect(Collectors.groupingBy(Appointment::getBarberId,
                        Collectors.mapping(a -> new Interval(a.getStartsAt(), a.getEndsAt()), Collectors.toList())));
        Map<UUID, List<Interval>> free = new HashMap<>();
        working.forEach((barberId, windows) -> {
            List<Interval> remaining = Interval.subtract(windows, busy.getOrDefault(barberId, List.of()));
            if (!remaining.isEmpty()) {
                free.put(barberId, remaining);
            }
        });
        return free;
    }

    /**
     * Inícios possíveis na grade do dia (múltiplos de {@code stepMinutes} a partir
     * da meia-noite) em que o serviço cabe inteiro num período livre.
     */
    static List<Slot> slots(Map<UUID, List<Interval>> free, LocalDate date, ZoneId zone, int durationMinutes,
                            int stepMinutes, Instant earliest) {
        List<Slot> slots = new ArrayList<>();
        if (free.isEmpty()) {
            return slots;
        }
        for (int minute = 0; minute + durationMinutes <= MINUTES_PER_DAY; minute += stepMinutes) {
            LocalTime time = LocalTime.MIDNIGHT.plusMinutes(minute);
            Instant start = date.atTime(time).atZone(zone).toInstant();
            if (start.isBefore(earliest)) {
                continue;
            }
            Interval wanted = new Interval(start, start.plusSeconds(durationMinutes * 60L));
            List<UUID> barbers = free.entrySet().stream()
                    .filter(e -> e.getValue().stream().anyMatch(w -> w.contains(wanted)))
                    .map(Map.Entry::getKey).sorted().toList();
            if (!barbers.isEmpty()) {
                slots.add(new Slot(time, barbers));
            }
        }
        return slots;
    }

    /** Se o período cabe inteiro num dos períodos livres. */
    static boolean fits(List<Interval> freeWindows, Interval wanted) {
        return freeWindows != null && freeWindows.stream().anyMatch(w -> w.contains(wanted));
    }
}
