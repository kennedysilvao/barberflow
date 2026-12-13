package br.com.barberflow.notification;

import br.com.barberflow.shared.persistence.TenantScopedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/**
 * Notificação a enviar (padrão outbox). É gravada na mesma transação que mudou o
 * agendamento; o envio acontece depois, em segundo plano. {@code dedupKey} é única
 * por barbearia: o mesmo evento nunca gera duas notificações.
 */
@Entity
@Table(name = "notification_outbox")
public class OutboxEntry extends TenantScopedEntity {

    @Column(name = "appointment_id", nullable = false, updatable = false)
    private UUID appointmentId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20, updatable = false)
    private NotificationKind kind;

    @Column(name = "dedup_key", nullable = false, length = 200, updatable = false)
    private String dedupKey;

    /** Horário do agendamento quando a notificação foi criada: se mudar, ela não vale mais. */
    @Column(name = "expected_starts_at", nullable = false, updatable = false)
    private Instant expectedStartsAt;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private OutboxStatus status;

    @Column(nullable = false)
    private int attempts;

    @Column(name = "next_attempt_at", nullable = false)
    private Instant nextAttemptAt;

    @Column(name = "lease_until")
    private Instant leaseUntil;

    @Column(name = "last_error", length = 300)
    private String lastError;

    @Column(name = "processed_at")
    private Instant processedAt;

    protected OutboxEntry() {}

    OutboxEntry(UUID appointmentId, NotificationKind kind, String dedupKey, Instant expectedStartsAt,
                Instant sendAt) {
        this.appointmentId = appointmentId;
        this.kind = kind;
        this.dedupKey = dedupKey;
        this.expectedStartsAt = expectedStartsAt;
        this.status = OutboxStatus.PENDING;
        this.nextAttemptAt = sendAt;
    }

    void lease(Instant until) {
        this.status = OutboxStatus.PROCESSING;
        this.leaseUntil = until;
    }

    void sent(Instant now) {
        this.attempts++;
        finish(OutboxStatus.SENT, null, now);
    }

    void failed(String error, Instant now) {
        this.attempts++;
        finish(OutboxStatus.FAILED, error, now);
    }

    void skip(SkipReason reason, Instant now) {
        finish(OutboxStatus.SKIPPED, reason.name(), now);
    }

    /** Falha temporária: conta a tentativa e reagenda. */
    void retryAt(Instant next, String error) {
        this.attempts++;
        waitUntil(next, error);
    }

    /** Integração indisponível: espera sem gastar tentativa. */
    void waitUntil(Instant next, String error) {
        this.status = OutboxStatus.PENDING;
        this.nextAttemptAt = next;
        this.leaseUntil = null;
        this.lastError = truncate(error);
    }

    private void finish(OutboxStatus status, String error, Instant now) {
        this.status = status;
        this.lastError = truncate(error);
        this.leaseUntil = null;
        this.processedAt = now;
    }

    private static String truncate(String text) {
        return text == null || text.length() <= 300 ? text : text.substring(0, 300);
    }

    public UUID getAppointmentId() { return appointmentId; }
    public NotificationKind getKind() { return kind; }
    public String getDedupKey() { return dedupKey; }
    public Instant getExpectedStartsAt() { return expectedStartsAt; }
    public OutboxStatus getStatus() { return status; }
    public int getAttempts() { return attempts; }
    public Instant getNextAttemptAt() { return nextAttemptAt; }
    public Instant getLeaseUntil() { return leaseUntil; }
    public String getLastError() { return lastError; }
    public Instant getProcessedAt() { return processedAt; }
}
