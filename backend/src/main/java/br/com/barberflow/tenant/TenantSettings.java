package br.com.barberflow.tenant;

import br.com.barberflow.shared.persistence.GlobalEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.UUID;

/**
 * Regras configuráveis da barbearia. A chave primária é o próprio tenant_id
 * (relação 1:1); isolada por RLS e sempre buscada pelo ID do contexto.
 */
@Entity
@Table(name = "tenant_settings")
@GlobalEntity("PK é o tenant_id (1:1 com tenants); isolada por RLS e lida apenas pelo tenant do contexto.")
public class TenantSettings {

    @Id
    @Column(name = "tenant_id")
    private UUID tenantId;

    @Column(name = "auto_confirm_appointments", nullable = false)
    private boolean autoConfirmAppointments = true;

    @Column(name = "min_advance_minutes", nullable = false)
    private int minAdvanceMinutes = 60;

    @Column(name = "max_days_ahead", nullable = false)
    private int maxDaysAhead = 30;

    @Column(name = "cancellation_min_hours", nullable = false)
    private int cancellationMinHours = 2;

    @Column(name = "slot_interval_minutes", nullable = false)
    private int slotIntervalMinutes = 15;

    @Column(name = "manager_can_manage_barbers", nullable = false)
    private boolean managerCanManageBarbers = true;

    @Column(name = "manager_can_view_revenue", nullable = false)
    private boolean managerCanViewRevenue = false;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Version
    private Long version;

    protected TenantSettings() {}

    public TenantSettings(UUID tenantId) {
        this.tenantId = tenantId;
    }

    @PrePersist
    void onPersist() {
        createdAt = updatedAt = Instant.now();
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = Instant.now();
    }

    public void update(BookingRules rules) {
        this.autoConfirmAppointments = rules.autoConfirmAppointments();
        this.minAdvanceMinutes = rules.minAdvanceMinutes();
        this.maxDaysAhead = rules.maxDaysAhead();
        this.cancellationMinHours = rules.cancellationMinHours();
        this.slotIntervalMinutes = rules.slotIntervalMinutes();
        this.managerCanManageBarbers = rules.managerCanManageBarbers();
        this.managerCanViewRevenue = rules.managerCanViewRevenue();
    }

    public UUID getTenantId() { return tenantId; }
    public boolean isAutoConfirmAppointments() { return autoConfirmAppointments; }
    public int getMinAdvanceMinutes() { return minAdvanceMinutes; }
    public int getMaxDaysAhead() { return maxDaysAhead; }
    public int getCancellationMinHours() { return cancellationMinHours; }
    public int getSlotIntervalMinutes() { return slotIntervalMinutes; }
    public boolean isManagerCanManageBarbers() { return managerCanManageBarbers; }
    public boolean isManagerCanViewRevenue() { return managerCanViewRevenue; }
}
