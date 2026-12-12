package br.com.barberflow.catalog;

import br.com.barberflow.shared.persistence.TenantScopedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.util.UUID;

/**
 * Habilita um barbeiro a executar um serviço. Entidade própria (e não
 * {@code @ManyToMany}) para que o tenant_id seja preenchido e filtrado como em
 * qualquer outra tabela da barbearia.
 */
@Entity
@Table(name = "barber_services")
public class BarberServiceLink extends TenantScopedEntity {

    @Column(name = "barber_id", nullable = false, updatable = false)
    private UUID barberId;

    @Column(name = "service_id", nullable = false, updatable = false)
    private UUID serviceId;

    protected BarberServiceLink() {}

    public BarberServiceLink(UUID barberId, UUID serviceId) {
        this.barberId = barberId;
        this.serviceId = serviceId;
    }

    public UUID getBarberId() { return barberId; }
    public UUID getServiceId() { return serviceId; }
}
