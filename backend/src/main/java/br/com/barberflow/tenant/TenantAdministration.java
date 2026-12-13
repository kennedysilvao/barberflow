package br.com.barberflow.tenant;

import br.com.barberflow.audit.AuditService;
import br.com.barberflow.shared.error.ApiException;
import br.com.barberflow.shared.tenancy.SystemAccess;
import br.com.barberflow.shared.tenancy.TenantTransactions;
import java.time.Clock;
import java.time.Instant;
import java.util.EnumMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Component;

/**
 * Operações da plataforma (SUPER_ADMIN) sobre qualquer barbearia: busca, edição dos dados
 * cadastrais e bloqueio/reativação. O bloqueio vale na hora: a cada requisição a sessão é
 * revalidada, o login é recusado e a página pública e o link de gestão deixam de responder.
 */
@Component
@SystemAccess("A administração da plataforma atua sobre barbearias sem estar em nenhuma delas.")
public class TenantAdministration {

    private final TenantRepository tenants;
    private final TenantTransactions tx;
    private final AuditService audit;
    private final Clock clock;

    public TenantAdministration(TenantRepository tenants, TenantTransactions tx, AuditService audit, Clock clock) {
        this.tenants = tenants;
        this.tx = tx;
        this.audit = audit;
        this.clock = clock;
    }

    public Page<Tenant> search(String query, TenantStatus status, Pageable pageable) {
        String q = query == null ? "" : query.trim().toLowerCase();
        String pattern = "%" + q.replace("\\", "").replace("%", "").replace("_", "") + "%";
        return tx.inSystem(() -> tenants.adminSearch(status, pattern, pageable));
    }

    public Tenant require(UUID id) {
        return tx.inSystem(() -> tenants.findById(id).orElseThrow(() -> ApiException.notFound("Barbearia")));
    }

    public Tenant updateProfile(UUID id, TenantProfile profile, UUID adminUserId) {
        return tx.inSystem(() -> {
            Tenant tenant = tenants.findById(id).orElseThrow(() -> ApiException.notFound("Barbearia"));
            tenant.updateProfile(profile);
            audit.recordFor(id, adminUserId, "TENANT_UPDATED_BY_PLATFORM", "tenant", id, null);
            return tenant;
        });
    }

    public Tenant changeStatus(UUID id, TenantStatus status, String reason, UUID adminUserId) {
        if (status == TenantStatus.BLOCKED && (reason == null || reason.isBlank())) {
            throw ApiException.unprocessable("REASON_REQUIRED", "Informe o motivo do bloqueio.");
        }
        return tx.inSystem(() -> {
            Tenant tenant = tenants.findById(id).orElseThrow(() -> ApiException.notFound("Barbearia"));
            if (tenant.getStatus() == status) {
                return tenant;
            }
            TenantStatus previous = tenant.getStatus();
            tenant.changeStatus(status, status == TenantStatus.ACTIVE ? null : reason, clock.instant());
            Map<String, Object> details = new java.util.LinkedHashMap<>();
            details.put("from", previous.name());
            details.put("to", status.name());
            if (reason != null) {
                details.put("reason", reason);
            }
            audit.recordFor(id, adminUserId, status == TenantStatus.ACTIVE ? "TENANT_ACTIVATED" : "TENANT_BLOCKED",
                    "tenant", id, details);
            return tenant;
        });
    }

    public record Counts(Map<TenantStatus, Long> byStatus, long createdSince) {}

    public Counts counts(Instant since) {
        return tx.inSystem(() -> {
            Map<TenantStatus, Long> byStatus = new EnumMap<>(TenantStatus.class);
            for (TenantStatus s : TenantStatus.values()) {
                byStatus.put(s, tenants.countByStatus(s));
            }
            return new Counts(byStatus, tenants.countByCreatedAtGreaterThanEqual(since));
        });
    }
}
