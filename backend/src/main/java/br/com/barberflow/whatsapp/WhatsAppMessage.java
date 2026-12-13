package br.com.barberflow.whatsapp;

import br.com.barberflow.shared.persistence.TenantScopedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/**
 * Registro de uma mensagem enviada (uma linha por notificação; as tentativas são
 * somadas). Não guarda texto nem telefone: o conteúdo é o do modelo aprovado.
 */
@Entity
@Table(name = "whatsapp_messages")
public class WhatsAppMessage extends TenantScopedEntity {

    @Column(name = "reference_id", nullable = false, updatable = false)
    private UUID referenceId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20, updatable = false)
    private TemplatePurpose purpose;

    @Column(name = "template_name", nullable = false, length = 512)
    private String templateName;

    @Column(nullable = false, length = 15)
    private String language;

    @Column(name = "customer_id")
    private UUID customerId;

    @Column(name = "appointment_id")
    private UUID appointmentId;

    @Column(length = 128)
    private String wamid;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private MessageStatus status;

    @Column(nullable = false)
    private int attempts;

    @Column(name = "error_code")
    private Integer errorCode;

    @Column(name = "error_title", length = 300)
    private String errorTitle;

    @Column(name = "accepted_at")
    private Instant acceptedAt;

    @Column(name = "status_updated_at")
    private Instant statusUpdatedAt;

    protected WhatsAppMessage() {}

    WhatsAppMessage(UUID referenceId, TemplatePurpose purpose, UUID customerId, UUID appointmentId,
                    String templateName, String language) {
        this.referenceId = referenceId;
        this.templateName = templateName;
        this.language = language;
        this.purpose = purpose;
        this.customerId = customerId;
        this.appointmentId = appointmentId;
        this.status = MessageStatus.ERROR;
    }

    void accepted(String templateName, String language, String wamid, Instant now) {
        useTemplate(templateName, language);
        this.attempts++;
        this.wamid = wamid;
        this.status = MessageStatus.ACCEPTED;
        this.acceptedAt = now;
        this.statusUpdatedAt = now;
        this.errorCode = null;
        this.errorTitle = null;
    }

    void attemptFailed(String templateName, String language, Integer code, String title, boolean definitive,
                       Instant now) {
        useTemplate(templateName, language);
        this.attempts++;
        this.status = definitive ? MessageStatus.FAILED : MessageStatus.ERROR;
        this.errorCode = code;
        this.errorTitle = truncate(title);
        this.statusUpdatedAt = now;
    }

    /** Aplica o status informado por webhook, se ele fizer o estado avançar. */
    boolean applyWebhookStatus(MessageStatus next, Instant at, Integer code, String title) {
        if (!status.canAdvanceTo(next)) {
            return false;
        }
        this.status = next;
        this.statusUpdatedAt = at;
        if (next == MessageStatus.FAILED) {
            this.errorCode = code;
            this.errorTitle = truncate(title);
        }
        return true;
    }

    private void useTemplate(String templateName, String language) {
        this.templateName = templateName;
        this.language = language;
    }

    static String truncate(String text) {
        if (text == null) {
            return null;
        }
        String clean = text.replaceAll("\\s+", " ").trim();
        return clean.length() <= 300 ? clean : clean.substring(0, 300);
    }

    public UUID getReferenceId() { return referenceId; }
    public TemplatePurpose getPurpose() { return purpose; }
    public String getTemplateName() { return templateName; }
    public String getLanguage() { return language; }
    public UUID getCustomerId() { return customerId; }
    public UUID getAppointmentId() { return appointmentId; }
    public String getWamid() { return wamid; }
    public MessageStatus getStatus() { return status; }
    public int getAttempts() { return attempts; }
    public Integer getErrorCode() { return errorCode; }
    public String getErrorTitle() { return errorTitle; }
    public Instant getAcceptedAt() { return acceptedAt; }
    public Instant getStatusUpdatedAt() { return statusUpdatedAt; }
}
