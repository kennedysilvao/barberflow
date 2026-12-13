package br.com.barberflow.subscription;

import br.com.barberflow.shared.persistence.TenantScopedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** Assinatura atual da barbearia (uma por tenant). Mudanças ficam na auditoria. */
@Entity
@Table(name = "tenant_subscriptions")
public class TenantSubscription extends TenantScopedEntity {

    @Column(name = "plan_id", nullable = false)
    private UUID planId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private SubscriptionStatus status;

    @Column(name = "started_at", nullable = false)
    private Instant startedAt;

    @Column(name = "trial_ends_at")
    private LocalDate trialEndsAt;

    @Column(name = "current_period_end")
    private LocalDate currentPeriodEnd;

    @Column(length = 500)
    private String notes;

    protected TenantSubscription() {}

    /** Criação em contexto de sistema (cadastro de barbearia). */
    TenantSubscription(UUID tenantId, UUID planId, SubscriptionStatus status, Instant startedAt) {
        super(tenantId);
        this.planId = planId;
        this.status = status;
        this.startedAt = startedAt;
    }

    void change(UUID planId, SubscriptionStatus status, LocalDate trialEndsAt, LocalDate currentPeriodEnd,
                String notes) {
        this.planId = planId;
        this.status = status;
        this.trialEndsAt = trialEndsAt;
        this.currentPeriodEnd = currentPeriodEnd;
        this.notes = notes;
    }

    public UUID getPlanId() { return planId; }
    public SubscriptionStatus getStatus() { return status; }
    public Instant getStartedAt() { return startedAt; }
    public LocalDate getTrialEndsAt() { return trialEndsAt; }
    public LocalDate getCurrentPeriodEnd() { return currentPeriodEnd; }
    public String getNotes() { return notes; }
}
