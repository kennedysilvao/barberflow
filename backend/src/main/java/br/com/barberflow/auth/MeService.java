package br.com.barberflow.auth;

import br.com.barberflow.auth.security.Permission;
import br.com.barberflow.shared.security.AuthenticatedUser;
import br.com.barberflow.shared.tenancy.TenantTransactions;
import br.com.barberflow.tenant.Tenant;
import br.com.barberflow.tenant.TenantService;
import br.com.barberflow.tenant.TenantService.SettingsView;
import br.com.barberflow.user.TenantRole;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;

/** Monta a visão "quem sou eu" usada pelo frontend (dados, barbearia ativa e permissões). */
@Service
public class MeService {

    public record MeResponse(UserInfo user, boolean superAdmin, TenantInfo tenant, List<String> permissions) {}

    public record UserInfo(UUID id, String fullName, String email) {}

    public record TenantInfo(UUID id, String slug, String tradeName, String role) {}

    private final TenantTransactions tx;
    private final TenantService tenantService;

    public MeService(TenantTransactions tx, TenantService tenantService) {
        this.tx = tx;
        this.tenantService = tenantService;
    }

    public MeResponse describe(AuthenticatedUser user) {
        TenantInfo tenant = null;
        List<String> permissions = List.of();
        if (user.tenantId() != null) {
            record Loaded(Tenant tenant, SettingsView settings) {}
            Loaded loaded = tx.inTenant(user.tenantId(),
                    () -> new Loaded(tenantService.current(), tenantService.settings()));
            Tenant t = loaded.tenant();
            tenant = new TenantInfo(t.getId(), t.getSlug(), t.getTradeName(), user.tenantRole());
            permissions = Permission.resolve(TenantRole.valueOf(user.tenantRole()),
                            loaded.settings().settings().isManagerCanManageBarbers(),
                            loaded.settings().settings().isManagerCanViewRevenue())
                    .stream().map(Enum::name).sorted().toList();
        }
        return new MeResponse(new UserInfo(user.userId(), user.fullName(), user.email()),
                user.superAdmin(), tenant, permissions);
    }
}
