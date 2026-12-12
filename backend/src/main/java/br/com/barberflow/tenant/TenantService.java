package br.com.barberflow.tenant;

import br.com.barberflow.audit.AuditService;
import br.com.barberflow.shared.error.ApiException;
import br.com.barberflow.shared.tenancy.TenantContext;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Operações sobre a barbearia do usuário autenticado (sempre o tenant do contexto). */
@Service
public class TenantService {

    private final TenantRepository tenants;
    private final AuditService audit;

    public TenantService(TenantRepository tenants, AuditService audit) {
        this.tenants = tenants;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public Tenant current() {
        return load();
    }

    @Transactional
    public Tenant updateCurrent(TenantProfile profile) {
        Tenant tenant = load();
        tenant.updateProfile(profile);
        audit.record("TENANT_PROFILE_UPDATED", "tenant", tenant.getId(), null);
        return tenant;
    }

    private Tenant load() {
        return tenants.findById(TenantContext.requireTenantId())
                .orElseThrow(() -> ApiException.notFound("Barbearia"));
    }
}
