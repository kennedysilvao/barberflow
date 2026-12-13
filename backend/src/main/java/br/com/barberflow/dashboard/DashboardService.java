package br.com.barberflow.dashboard;

import br.com.barberflow.appointment.Actor;
import br.com.barberflow.appointment.AppointmentFact;
import br.com.barberflow.appointment.AppointmentService;
import br.com.barberflow.appointment.AppointmentSource;
import br.com.barberflow.appointment.AppointmentStatus;
import br.com.barberflow.barber.Barber;
import br.com.barberflow.barber.BarberService;
import br.com.barberflow.shared.error.ApiException;
import br.com.barberflow.shared.security.CurrentUser;
import br.com.barberflow.tenant.TenantService;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Indicadores da barbearia atual. Os agendamentos entram no período pela data de início,
 * no fuso da barbearia. O faturamento estimado soma o preço registrado nos agendamentos
 * concluídos: não é fluxo de caixa nem lucro.
 *
 * <p>Os valores são calculados em memória a partir de uma projeção enxuta. Assim a
 * divisão por dia respeita o fuso da barbearia sem SQL nativo. O período é limitado a 366 dias.
 */
@Service
public class DashboardService {

    static final int MAX_PERIOD_DAYS = 366;

    /** Situação atual, independente do período filtrado. */
    public record Snapshot(LocalDate today, int todayCount, LocalDate weekStart, LocalDate weekEnd, int weekCount,
                           long upcomingCount) {}

    public record Totals(int total, int pending, int confirmed, int completed, int cancelled,
                         int cancelledByCustomer, int cancelledByStaff, int noShow, int online, int staff,
                         Long revenueCents, Long averageTicketCents) {}

    public record DayPoint(LocalDate date, int total, int completed, int cancelled, Long revenueCents) {}

    /** {@code booked} = agendamentos não cancelados. */
    public record ServiceRow(UUID serviceId, String name, int booked, int completed, Long revenueCents) {}

    public record BarberRow(UUID barberId, String name, boolean active, int booked, int completed, int cancelled,
                            int noShow, Long revenueCents) {}

    public record Dashboard(LocalDate from, LocalDate to, String timezone, boolean revenueVisible, Snapshot snapshot,
                            Totals totals, List<DayPoint> daily, List<ServiceRow> services, List<BarberRow> barbers) {}

    /** Agendamentos do período com os nomes já resolvidos (para relatórios). */
    public record PeriodData(LocalDate from, LocalDate to, ZoneId zone, boolean revenueVisible,
                             List<AppointmentFact> facts, Map<UUID, Barber> barbers) {}

    private final AppointmentService appointments;
    private final BarberService barbers;
    private final TenantService tenants;
    private final Clock clock;

    public DashboardService(AppointmentService appointments, BarberService barbers, TenantService tenants,
                            Clock clock) {
        this.appointments = appointments;
        this.barbers = barbers;
        this.tenants = tenants;
        this.clock = clock;
    }

    /** Usuário atual pode ver o faturamento? */
    public static boolean revenueVisible() {
        return CurrentUser.hasAuthority("REVENUE_VIEW");
    }

    @Transactional(readOnly = true)
    public Dashboard dashboard(LocalDate from, LocalDate to) {
        PeriodData data = period(from, to);
        boolean money = data.revenueVisible();
        ZoneId zone = data.zone();

        Map<LocalDate, int[]> days = new LinkedHashMap<>();
        Map<LocalDate, Long> dayRevenue = new LinkedHashMap<>();
        for (LocalDate d = from; !d.isAfter(to); d = d.plusDays(1)) {
            days.put(d, new int[3]);
            dayRevenue.put(d, 0L);
        }
        Map<UUID, ServiceAcc> services = new LinkedHashMap<>();
        Map<UUID, BarberAcc> barberStats = new LinkedHashMap<>();
        data.barbers().values().stream().filter(Barber::isActive)
                .forEach(b -> barberStats.put(b.getId(), new BarberAcc()));

        int pending = 0, confirmed = 0, completed = 0, cancelled = 0, byCustomer = 0, noShow = 0, online = 0;
        long revenue = 0;
        for (AppointmentFact f : data.facts()) {
            LocalDate day = f.startsAt().atZone(zone).toLocalDate();
            int[] point = days.get(day);
            point[0]++;
            ServiceAcc service = services.computeIfAbsent(f.serviceId(), id -> new ServiceAcc());
            service.name = f.serviceName();
            BarberAcc barber = barberStats.computeIfAbsent(f.barberId(), id -> new BarberAcc());
            if (f.source() == AppointmentSource.ONLINE) {
                online++;
            }
            switch (f.status()) {
                case PENDING -> pending++;
                case CONFIRMED -> confirmed++;
                case COMPLETED -> {
                    completed++;
                    revenue += f.priceCents();
                    point[1]++;
                    dayRevenue.merge(day, (long) f.priceCents(), Long::sum);
                    service.completed++;
                    service.revenue += f.priceCents();
                    barber.completed++;
                    barber.revenue += f.priceCents();
                }
                case CANCELLED -> {
                    cancelled++;
                    point[2]++;
                    barber.cancelled++;
                    if (f.cancelledBy() == Actor.CUSTOMER) {
                        byCustomer++;
                    }
                }
                case NO_SHOW -> {
                    noShow++;
                    barber.noShow++;
                }
            }
            if (f.status() != AppointmentStatus.CANCELLED) {
                service.booked++;
                barber.booked++;
            }
        }

        int total = data.facts().size();
        Totals totals = new Totals(total, pending, confirmed, completed, cancelled, byCustomer, cancelled - byCustomer,
                noShow, online, total - online, money ? revenue : null,
                money ? (completed == 0 ? 0L : Math.round((double) revenue / completed)) : null);

        List<DayPoint> daily = days.entrySet().stream()
                .map(e -> new DayPoint(e.getKey(), e.getValue()[0], e.getValue()[1], e.getValue()[2],
                        money ? dayRevenue.get(e.getKey()) : null))
                .toList();

        List<ServiceRow> serviceRows = services.entrySet().stream()
                .map(e -> new ServiceRow(e.getKey(), e.getValue().name, e.getValue().booked, e.getValue().completed,
                        money ? e.getValue().revenue : null))
                .filter(r -> r.booked() > 0)
                .sorted(Comparator.comparingInt(ServiceRow::booked).reversed()
                        .thenComparing(ServiceRow::name, String.CASE_INSENSITIVE_ORDER))
                .toList();

        List<BarberRow> barberRows = barberStats.entrySet().stream()
                .map(e -> {
                    Barber b = data.barbers().get(e.getKey());
                    BarberAcc a = e.getValue();
                    return new BarberRow(e.getKey(), b == null ? "Barbeiro removido" : b.getName(),
                            b != null && b.isActive(), a.booked, a.completed, a.cancelled, a.noShow,
                            money ? a.revenue : null);
                })
                .sorted(Comparator.comparingInt(BarberRow::booked).reversed()
                        .thenComparing(BarberRow::name, String.CASE_INSENSITIVE_ORDER))
                .toList();

        return new Dashboard(from, to, zone.getId(), money, snapshot(zone), totals, daily, serviceRows, barberRows);
    }

    /** Valida o período e carrega os agendamentos e barbeiros envolvidos. */
    @Transactional(readOnly = true)
    public PeriodData period(LocalDate from, LocalDate to) {
        if (from == null || to == null || to.isBefore(from) || ChronoUnit.DAYS.between(from, to) >= MAX_PERIOD_DAYS) {
            throw ApiException.unprocessable("INVALID_PERIOD", "Escolha um período de até 366 dias.");
        }
        ZoneId zone = tenants.zone();
        Instant start = from.atStartOfDay(zone).toInstant();
        Instant end = to.plusDays(1).atStartOfDay(zone).toInstant();
        List<AppointmentFact> facts = appointments.factsBetween(start, end);
        Map<UUID, Barber> byId = new LinkedHashMap<>();
        barbers.list().forEach(v -> byId.put(v.barber().getId(), v.barber()));
        return new PeriodData(from, to, zone, revenueVisible(), facts, byId);
    }

    private Snapshot snapshot(ZoneId zone) {
        Instant now = clock.instant();
        LocalDate today = now.atZone(zone).toLocalDate();
        LocalDate weekStart = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        LocalDate weekEnd = weekStart.plusDays(6);
        List<AppointmentFact> week = appointments.factsBetween(weekStart.atStartOfDay(zone).toInstant(),
                weekEnd.plusDays(1).atStartOfDay(zone).toInstant());
        int weekCount = 0, todayCount = 0;
        for (AppointmentFact f : week) {
            if (f.status() == AppointmentStatus.CANCELLED) {
                continue;
            }
            weekCount++;
            if (f.startsAt().atZone(zone).toLocalDate().equals(today)) {
                todayCount++;
            }
        }
        return new Snapshot(today, todayCount, weekStart, weekEnd, weekCount, appointments.countOpenFrom(now));
    }

    private static final class ServiceAcc {
        String name;
        int booked;
        int completed;
        long revenue;
    }

    private static final class BarberAcc {
        int booked;
        int completed;
        int cancelled;
        int noShow;
        long revenue;
    }

}
