package br.com.barberflow.catalog;

import br.com.barberflow.shared.persistence.TenantScopedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

/**
 * Serviço oferecido pela barbearia (corte, barba...). Chamado de "offering" no
 * código para não colidir com o conceito de serviço do Spring.
 * O preço vigente é copiado para o agendamento no momento da reserva (Fase 3).
 */
@Entity
@Table(name = "services")
public class ServiceOffering extends TenantScopedEntity {

    @Column(nullable = false, length = 80)
    private String name;

    @Column(length = 500)
    private String description;

    @Column(name = "price_cents", nullable = false)
    private int priceCents;

    @Column(name = "duration_minutes", nullable = false)
    private int durationMinutes;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ServiceStatus status = ServiceStatus.ACTIVE;

    protected ServiceOffering() {}

    public ServiceOffering(ServiceDetails details) {
        update(details);
    }

    public void update(ServiceDetails d) {
        this.name = d.name();
        this.description = d.description();
        this.priceCents = d.priceCents();
        this.durationMinutes = d.durationMinutes();
    }

    public void changeStatus(ServiceStatus status) {
        this.status = status;
    }

    public boolean isActive() {
        return status == ServiceStatus.ACTIVE;
    }

    public String getName() { return name; }
    public String getDescription() { return description; }
    public int getPriceCents() { return priceCents; }
    public int getDurationMinutes() { return durationMinutes; }
    public ServiceStatus getStatus() { return status; }
}
