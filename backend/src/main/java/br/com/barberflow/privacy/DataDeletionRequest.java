package br.com.barberflow.privacy;

import br.com.barberflow.shared.persistence.TenantScopedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/**
 * Solicitação de exclusão de dados pessoais de um cliente (LGPD, art. 18). Fica
 * registrada mesmo depois de atendida, como comprovação, e é apagada pela política
 * de retenção junto com os registros de auditoria.
 */
@Entity
@Table(name = "data_deletion_requests")
public class DataDeletionRequest extends TenantScopedEntity {

    @Column(name = "customer_id", nullable = false, updatable = false)
    private UUID customerId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20, updatable = false)
    private DeletionRequestSource source;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private DeletionRequestStatus status;

    @Column(name = "requested_at", nullable = false, updatable = false)
    private Instant requestedAt;

    @Column(name = "resolved_at")
    private Instant resolvedAt;

    @Column(name = "resolved_by")
    private UUID resolvedBy;

    @Column(name = "resolution_note", length = 300)
    private String resolutionNote;

    protected DataDeletionRequest() {}

    DataDeletionRequest(UUID customerId, DeletionRequestSource source, Instant now) {
        this.customerId = customerId;
        this.source = source;
        this.status = DeletionRequestStatus.PENDING;
        this.requestedAt = now;
    }

    void complete(UUID userId, Instant now) {
        this.status = DeletionRequestStatus.COMPLETED;
        this.resolvedBy = userId;
        this.resolvedAt = now;
    }

    void reject(UUID userId, String note, Instant now) {
        this.status = DeletionRequestStatus.REJECTED;
        this.resolvedBy = userId;
        this.resolutionNote = note;
        this.resolvedAt = now;
    }

    public UUID getCustomerId() { return customerId; }
    public DeletionRequestSource getSource() { return source; }
    public DeletionRequestStatus getStatus() { return status; }
    public Instant getRequestedAt() { return requestedAt; }
    public Instant getResolvedAt() { return resolvedAt; }
    public UUID getResolvedBy() { return resolvedBy; }
    public String getResolutionNote() { return resolutionNote; }
}
