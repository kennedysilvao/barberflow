package br.com.barberflow.tenant;

import br.com.barberflow.shared.tenancy.SystemAccess;
import br.com.barberflow.shared.tenancy.TenantTransactions;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Component;

/** Consulta de barbearias para a administração da plataforma (SUPER_ADMIN). */
@Component
@SystemAccess("A administração da plataforma consulta barbearias sem estar em nenhuma delas.")
public class TenantDirectory {

    public record TenantSummary(UUID id, String tradeName, String slug, boolean active) {}

    private final TenantRepository tenants;
    private final TenantTransactions tx;

    public TenantDirectory(TenantRepository tenants, TenantTransactions tx) {
        this.tenants = tenants;
        this.tx = tx;
    }

    public Optional<TenantSummary> find(UUID id) {
        return tx.inSystem(() -> tenants.findById(id).map(TenantDirectory::summary));
    }

    /** Busca por nome ou endereço (slug); sem termo, as mais recentes. */
    public List<TenantSummary> search(String query, int limit) {
        String q = query == null ? "" : query.trim();
        return tx.inSystem(() -> (q.isEmpty()
                ? tenants.findAllByOrderByCreatedAtDesc(Limit.of(limit))
                : tenants.findAllByTradeNameContainingIgnoreCaseOrSlugContainingOrderByTradeNameAsc(
                        q, q.toLowerCase(), Limit.of(limit)))
                .stream().map(TenantDirectory::summary).toList());
    }

    private static TenantSummary summary(Tenant t) {
        return new TenantSummary(t.getId(), t.getTradeName(), t.getSlug(), t.isActive());
    }
}
