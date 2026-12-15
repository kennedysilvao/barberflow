package br.com.barberflow.tenant;

import br.com.barberflow.shared.tenancy.SystemAccess;
import br.com.barberflow.shared.tenancy.TenantTransactions;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Resolve o endereço público ({@code /b/<slug>}) para o ID da barbearia. Só
 * barbearias ativas são encontradas. Devolve apenas o ID: o restante da página
 * pública roda no contexto desse tenant, com o isolamento normal.
 */
@Component
@SystemAccess("A página pública e os processos em segundo plano não têm sessão; o slug ou o ID identifica a barbearia.")
public class PublicTenantDirectory {

    private final TenantRepository tenants;
    private final TenantTransactions tx;

    public PublicTenantDirectory(TenantRepository tenants, TenantTransactions tx) {
        this.tenants = tenants;
        this.tx = tx;
    }

    /** A barbearia existe e está ativa? (link de gestão do cliente, notificações). */
    public boolean isActive(UUID tenantId) {
        return tenantId != null && tx.inSystem(() -> tenants.findById(tenantId).map(Tenant::isActive).orElse(false));
    }

    /** Barbearias ativas (processos em segundo plano, como os lembretes por e-mail). */
    public List<UUID> activeIds() {
        return tx.inSystem(() -> tenants.findIdsByStatus(TenantStatus.ACTIVE));
    }

    public Optional<UUID> findActiveId(String slug) {
        if (slug == null || !SlugPolicy.isValid(slug)) {
            return Optional.empty();
        }
        return tx.inSystem(() -> tenants.findBySlug(slug).filter(Tenant::isActive).map(Tenant::getId));
    }
}
