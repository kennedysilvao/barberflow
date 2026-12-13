package br.com.barberflow.appointment;

import br.com.barberflow.shared.persistence.TenantScopedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/** Registro imutável de cada mudança de um agendamento (status, remarcação, edição). */
@Entity
@Table(name = "appointment_status_history")
public class AppointmentHistory extends TenantScopedEntity {

    @Column(name = "appointment_id", nullable = false, updatable = false)
    private UUID appointmentId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20, updatable = false)
    private HistoryEvent event;

    @Enumerated(EnumType.STRING)
    @Column(name = "from_status", length = 20, updatable = false)
    private AppointmentStatus fromStatus;

    @Enumerated(EnumType.STRING)
    @Column(name = "to_status", nullable = false, length = 20, updatable = false)
    private AppointmentStatus toStatus;

    @Column(name = "previous_starts_at", updatable = false)
    private Instant previousStartsAt;

    @Column(name = "previous_barber_id", updatable = false)
    private UUID previousBarberId;

    @Enumerated(EnumType.STRING)
    @Column(name = "actor_type", nullable = false, length = 20, updatable = false)
    private Actor actorType;

    @Column(name = "actor_user_id", updatable = false)
    private UUID actorUserId;

    @Column(length = 300, updatable = false)
    private String reason;

    protected AppointmentHistory() {}

    AppointmentHistory(UUID appointmentId, HistoryEvent event, AppointmentStatus fromStatus,
                       AppointmentStatus toStatus, Instant previousStartsAt, UUID previousBarberId,
                       Actor actorType, UUID actorUserId, String reason) {
        this.appointmentId = appointmentId;
        this.event = event;
        this.fromStatus = fromStatus;
        this.toStatus = toStatus;
        this.previousStartsAt = previousStartsAt;
        this.previousBarberId = previousBarberId;
        this.actorType = actorType;
        this.actorUserId = actorUserId;
        this.reason = reason;
    }

    public UUID getAppointmentId() { return appointmentId; }
    public HistoryEvent getEvent() { return event; }
    public AppointmentStatus getFromStatus() { return fromStatus; }
    public AppointmentStatus getToStatus() { return toStatus; }
    public Instant getPreviousStartsAt() { return previousStartsAt; }
    public UUID getPreviousBarberId() { return previousBarberId; }
    public Actor getActorType() { return actorType; }
    public UUID getActorUserId() { return actorUserId; }
    public String getReason() { return reason; }

    /** Exclusão de dados do cliente: o motivo escrito por ele pode identificá-lo. */
    void eraseCustomerReason() {
        if (actorType == Actor.CUSTOMER) {
            this.reason = null;
        }
    }
}
