package br.com.barberflow.platform;

import br.com.barberflow.appointment.AppointmentRepository;
import br.com.barberflow.barber.BarberRepository;
import br.com.barberflow.barber.BarberStatus;
import br.com.barberflow.shared.tenancy.SystemAccess;
import br.com.barberflow.shared.tenancy.TenantTransactions;
import br.com.barberflow.user.MembershipStatus;
import br.com.barberflow.user.TenantUserRepository;
import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Contagens agregadas por barbearia para o painel da plataforma. Só números: nenhum dado
 * de cliente, agendamento ou mensagem sai daqui.
 */
@Component
@SystemAccess("Indicadores da plataforma somam dados de todas as barbearias.")
public class PlatformMetrics {

    public record Usage(long activeUsers, long activeBarbers, long appointments, long appointmentsRecent) {
        static final Usage EMPTY = new Usage(0, 0, 0, 0);
    }

    public record Totals(long activeUsers, long activeBarbers, long appointmentsRecent) {}

    private final TenantUserRepository memberships;
    private final BarberRepository barbers;
    private final AppointmentRepository appointments;
    private final TenantTransactions tx;

    public PlatformMetrics(TenantUserRepository memberships, BarberRepository barbers,
                           AppointmentRepository appointments, TenantTransactions tx) {
        this.memberships = memberships;
        this.barbers = barbers;
        this.appointments = appointments;
        this.tx = tx;
    }

    /** @param recentSince início da janela de "agendamentos recentes" (criados desde). */
    public Map<UUID, Usage> usage(Collection<UUID> tenantIds, Instant recentSince) {
        if (tenantIds.isEmpty()) {
            return Map.of();
        }
        return tx.inSystem(() -> {
            Map<UUID, Long> users = toMap(memberships.countByTenant(MembershipStatus.ACTIVE, tenantIds));
            Map<UUID, Long> activeBarbers = toMap(barbers.countByTenant(BarberStatus.ACTIVE, tenantIds));
            Map<UUID, long[]> appts = new HashMap<>();
            for (Object[] r : appointments.countByTenant(tenantIds, recentSince)) {
                appts.put((UUID) r[0], new long[] {num(r[1]), num(r[2])});
            }
            Map<UUID, Usage> result = new HashMap<>();
            for (UUID id : tenantIds) {
                long[] a = appts.getOrDefault(id, new long[2]);
                result.put(id, new Usage(users.getOrDefault(id, 0L), activeBarbers.getOrDefault(id, 0L), a[0], a[1]));
            }
            return result;
        });
    }

    public Totals totals(Instant recentSince) {
        return tx.inSystem(() -> new Totals(memberships.countByStatus(MembershipStatus.ACTIVE),
                barbers.countByStatus(BarberStatus.ACTIVE), appointments.countByCreatedAtGreaterThanEqual(recentSince)));
    }

    private static Map<UUID, Long> toMap(List<Object[]> rows) {
        Map<UUID, Long> map = new HashMap<>();
        rows.forEach(r -> map.put((UUID) r[0], num(r[1])));
        return map;
    }

    private static long num(Object value) {
        return value == null ? 0 : ((Number) value).longValue();
    }
}
