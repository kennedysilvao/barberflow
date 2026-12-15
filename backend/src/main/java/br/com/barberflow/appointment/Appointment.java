package br.com.barberflow.appointment;

import br.com.barberflow.catalog.ServiceOffering;
import br.com.barberflow.shared.persistence.TenantScopedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/**
 * Agendamento de um serviço com um barbeiro. Nome, preço e duração do serviço
 * são copiados no momento da marcação para preservar o histórico.
 * Horários são instantes (UTC); a conversão usa o fuso da barbearia.
 */
@Entity
@Table(name = "appointments")
public class Appointment extends TenantScopedEntity {

    @Column(name = "customer_id", nullable = false, updatable = false)
    private UUID customerId;

    @Column(name = "barber_id", nullable = false)
    private UUID barberId;

    @Column(name = "service_id", nullable = false)
    private UUID serviceId;

    @Column(name = "starts_at", nullable = false)
    private Instant startsAt;

    @Column(name = "ends_at", nullable = false)
    private Instant endsAt;

    @Column(name = "service_name", nullable = false, length = 120)
    private String serviceName;

    @Column(name = "price_cents", nullable = false)
    private int priceCents;

    @Column(name = "duration_minutes", nullable = false)
    private int durationMinutes;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private AppointmentStatus status;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20, updatable = false)
    private AppointmentSource source;

    @Column(length = 1000)
    private String notes;

    @Column(name = "cancellation_reason", length = 300)
    private String cancellationReason;

    @Enumerated(EnumType.STRING)
    @Column(name = "cancelled_by", length = 20)
    private Actor cancelledBy;

    @Column(name = "cancelled_at")
    private Instant cancelledAt;

    @Column(name = "created_by", updatable = false)
    private UUID createdBy;

    @Column(name = "idempotency_key", updatable = false)
    private UUID idempotencyKey;

    @Column(name = "manage_token_hash")
    private byte[] manageTokenHash;

    /** E-mail informado na página pública; as notificações deste agendamento vão para ele. */
    @Column(name = "contact_email", length = 254)
    private String contactEmail;

    /** Quando o horário foi definido pela última vez (criação ou remarcação). */
    @Column(name = "schedule_changed_at", nullable = false)
    private Instant scheduleChangedAt;

    protected Appointment() {}

    public Appointment(UUID customerId, UUID barberId, ServiceOffering service, Instant startsAt,
                       AppointmentStatus status, AppointmentSource source, String notes, UUID createdBy,
                       UUID idempotencyKey) {
        this.customerId = customerId;
        this.barberId = barberId;
        this.status = status;
        this.source = source;
        this.notes = notes;
        this.createdBy = createdBy;
        this.idempotencyKey = idempotencyKey;
        useService(service);
        moveTo(barberId, startsAt);
    }

    /** Troca o serviço, copiando nome, preço e duração atuais. O fim é recalculado. */
    void useService(ServiceOffering service) {
        this.serviceId = service.getId();
        this.serviceName = service.getName();
        this.priceCents = service.getPriceCents();
        this.durationMinutes = service.getDurationMinutes();
        if (startsAt != null) {
            this.endsAt = startsAt.plusSeconds(durationMinutes * 60L);
        }
    }

    void moveTo(UUID barberId, Instant startsAt) {
        if (!startsAt.equals(this.startsAt)) {
            this.scheduleChangedAt = Instant.now();
        }
        this.barberId = barberId;
        this.startsAt = startsAt;
        this.endsAt = startsAt.plusSeconds(durationMinutes * 60L);
    }

    void changeNotes(String notes) {
        this.notes = notes;
    }

    void changeStatus(AppointmentStatus target) {
        this.status = target;
    }

    void cancel(Actor by, String reason, Instant now) {
        this.status = AppointmentStatus.CANCELLED;
        this.cancelledBy = by;
        this.cancellationReason = reason;
        this.cancelledAt = now;
    }

    void assignManageToken(byte[] hash) {
        this.manageTokenHash = hash;
    }

    void useContactEmail(String email) {
        this.contactEmail = email;
    }

    /**
     * Exclusão de dados do cliente (LGPD): apaga textos livres que podem identificá-lo
     * e o e-mail de contato, e invalida o link de gestão. Horário, serviço e valor
     * ficam para o histórico.
     */
    void eraseCustomerData() {
        this.notes = null;
        this.contactEmail = null;
        if (cancelledBy == Actor.CUSTOMER) {
            this.cancellationReason = null;
        }
        this.manageTokenHash = null;
    }

    public UUID getCustomerId() { return customerId; }
    public UUID getBarberId() { return barberId; }
    public UUID getServiceId() { return serviceId; }
    public Instant getStartsAt() { return startsAt; }
    public Instant getEndsAt() { return endsAt; }
    public String getServiceName() { return serviceName; }
    public int getPriceCents() { return priceCents; }
    public int getDurationMinutes() { return durationMinutes; }
    public AppointmentStatus getStatus() { return status; }
    public AppointmentSource getSource() { return source; }
    public String getNotes() { return notes; }
    public String getCancellationReason() { return cancellationReason; }
    public Actor getCancelledBy() { return cancelledBy; }
    public Instant getCancelledAt() { return cancelledAt; }
    public UUID getCreatedBy() { return createdBy; }
    public Instant getScheduleChangedAt() { return scheduleChangedAt; }
    public String getContactEmail() { return contactEmail; }

    /** Para onde vão as notificações: o e-mail da reserva online ou o do cadastro do cliente. */
    public String notificationEmail(String customerEmail) {
        return contactEmail != null ? contactEmail : customerEmail;
    }
}
