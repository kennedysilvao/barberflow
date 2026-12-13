package br.com.barberflow.subscription;

import br.com.barberflow.shared.persistence.BaseEntity;
import br.com.barberflow.shared.persistence.GlobalEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** Plano do catálogo da plataforma. Limites nulos = sem limite; preço apenas informativo. */
@Entity
@Table(name = "subscription_plans")
@GlobalEntity("Catálogo da plataforma, compartilhado por todas as barbearias; alterado só pelo SUPER_ADMIN.")
public class SubscriptionPlan extends BaseEntity {

    @Column(nullable = false, length = 40, updatable = false)
    private String code;

    @Column(nullable = false, length = 80)
    private String name;

    @Column(length = 500)
    private String description;

    @Column(name = "price_cents")
    private Integer priceCents;

    @Column(name = "max_barbers")
    private Integer maxBarbers;

    @Column(name = "max_staff_users")
    private Integer maxStaffUsers;

    @Column(name = "whatsapp_enabled", nullable = false)
    private boolean whatsappEnabled = true;

    @Column(name = "is_default", nullable = false)
    private boolean defaultPlan;

    @Column(nullable = false)
    private boolean active = true;

    protected SubscriptionPlan() {}

    public SubscriptionPlan(String code, PlanTerms terms) {
        this.code = code;
        update(terms);
    }

    void update(PlanTerms terms) {
        this.name = terms.name();
        this.description = terms.description();
        this.priceCents = terms.priceCents();
        this.maxBarbers = terms.maxBarbers();
        this.maxStaffUsers = terms.maxStaffUsers();
        this.whatsappEnabled = terms.whatsappEnabled();
    }

    void markDefault(boolean value) {
        this.defaultPlan = value;
    }

    void changeActive(boolean value) {
        this.active = value;
    }

    public String getCode() { return code; }
    public String getName() { return name; }
    public String getDescription() { return description; }
    public Integer getPriceCents() { return priceCents; }
    public Integer getMaxBarbers() { return maxBarbers; }
    public Integer getMaxStaffUsers() { return maxStaffUsers; }
    public boolean isWhatsappEnabled() { return whatsappEnabled; }
    public boolean isDefaultPlan() { return defaultPlan; }
    public boolean isActive() { return active; }
}
