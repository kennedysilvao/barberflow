package br.com.barberflow.appointment;

import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/**
 * Ciclo de vida do agendamento:
 * <pre>
 *   PENDING ──► CONFIRMED ──► COMPLETED
 *      │            ├───────► NO_SHOW
 *      └────────────┴───────► CANCELLED
 * </pre>
 * Concluído, não compareceu e cancelado são finais.
 */
public enum AppointmentStatus {
    PENDING, CONFIRMED, COMPLETED, CANCELLED, NO_SHOW;

    /** Status que ocupam a agenda (mesma condição da exclusion constraint no banco). */
    public static final Set<AppointmentStatus> OCCUPYING = EnumSet.of(PENDING, CONFIRMED, COMPLETED);

    /** Status em que o agendamento ainda pode ser remarcado ou cancelado. */
    public static final Set<AppointmentStatus> OPEN = EnumSet.of(PENDING, CONFIRMED);

    private static final Map<AppointmentStatus, Set<AppointmentStatus>> NEXT = Map.of(
            PENDING, EnumSet.of(CONFIRMED, CANCELLED),
            CONFIRMED, EnumSet.of(COMPLETED, NO_SHOW, CANCELLED),
            COMPLETED, EnumSet.noneOf(AppointmentStatus.class),
            CANCELLED, EnumSet.noneOf(AppointmentStatus.class),
            NO_SHOW, EnumSet.noneOf(AppointmentStatus.class));

    public boolean canMoveTo(AppointmentStatus target) {
        return NEXT.get(this).contains(target);
    }

    public boolean isOpen() {
        return OPEN.contains(this);
    }
}
