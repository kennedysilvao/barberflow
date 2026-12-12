package br.com.barberflow.shared.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.MappedSuperclass;
import java.util.UUID;
import org.hibernate.annotations.TenantId;

/**
 * Base de toda entidade que pertence a uma barbearia.
 *
 * <p>{@link TenantId} faz o Hibernate:
 * <ul>
 *   <li>preencher {@code tenant_id} automaticamente no INSERT com o tenant atual;</li>
 *   <li>adicionar {@code tenant_id = ?} em toda consulta, inclusive busca por ID,
 *       UPDATE e DELETE.</li>
 * </ul>
 * Um teste de arquitetura exige que toda {@code @Entity} estenda esta classe ou
 * seja marcada explicitamente com {@link GlobalEntity}.
 */
@MappedSuperclass
public abstract class TenantScopedEntity extends BaseEntity {

    @TenantId
    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    protected TenantScopedEntity() {}

    /**
     * Permite definir o tenant explicitamente apenas em contexto de sistema
     * (ex.: cadastro de uma nova barbearia). Em contexto de tenant, o Hibernate
     * rejeita valores diferentes do tenant atual.
     */
    protected TenantScopedEntity(UUID tenantId) {
        this.tenantId = tenantId;
    }

    public UUID getTenantId() {
        return tenantId;
    }
}
