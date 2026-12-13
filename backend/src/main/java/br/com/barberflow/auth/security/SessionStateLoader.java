package br.com.barberflow.auth.security;

import br.com.barberflow.shared.security.AuthenticatedUser;
import br.com.barberflow.shared.tenancy.SystemAccess;
import br.com.barberflow.shared.tenancy.TenantTransactions;
import br.com.barberflow.tenant.Tenant;
import br.com.barberflow.tenant.TenantRepository;
import br.com.barberflow.tenant.TenantSettings;
import br.com.barberflow.tenant.TenantSettingsRepository;
import br.com.barberflow.user.TenantRole;
import br.com.barberflow.user.TenantUserRepository;
import br.com.barberflow.user.User;
import br.com.barberflow.user.UserRepository;
import java.util.Optional;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * Revalida a sessão a cada requisição: usuário ativo, vínculo ativo, barbearia ativa
 * e perfil atual. Assim, bloqueios e mudanças de perfil valem imediatamente.
 */
@Component
@SystemAccess("Valida o vínculo do usuário com a barbearia antes de o contexto de tenant existir.")
public class SessionStateLoader {

    /** Usuário com perfil atualizado e permissões efetivas nesta requisição. */
    public record SessionState(AuthenticatedUser user, Set<Permission> permissions) {}

    private final TenantTransactions tx;
    private final UserRepository users;
    private final TenantUserRepository memberships;
    private final TenantRepository tenants;
    private final TenantSettingsRepository settings;

    public SessionStateLoader(TenantTransactions tx, UserRepository users, TenantUserRepository memberships,
                              TenantRepository tenants, TenantSettingsRepository settings) {
        this.tx = tx;
        this.users = users;
        this.memberships = memberships;
        this.tenants = tenants;
        this.settings = settings;
    }

    /** @return o estado atualizado da sessão, ou vazio se ela não é mais válida. */
    public Optional<SessionState> refresh(AuthenticatedUser principal) {
        return tx.inSystem(() -> {
            Optional<User> user = users.findById(principal.userId()).filter(User::isActive);
            if (user.isEmpty()) {
                return Optional.empty();
            }
            if (principal.tenantId() == null) {
                return user.get().isSuperAdmin()
                        ? Optional.of(new SessionState(principal.withTenantRole(null), Set.of()))
                        : Optional.empty();
            }
            return memberships.findMembership(principal.membershipId(), principal.userId())
                    .filter(m -> m.isActive() && m.getTenantId().equals(principal.tenantId()))
                    .filter(m -> tenants.findById(m.getTenantId()).map(Tenant::isActive).orElse(false))
                    .map(m -> {
                        Optional<TenantSettings> options = settings.findById(m.getTenantId());
                        return new SessionState(principal.withTenantRole(m.getRole().name()),
                                Permission.resolve(m.getRole(),
                                        options.map(TenantSettings::isManagerCanManageBarbers).orElse(false),
                                        options.map(TenantSettings::isManagerCanViewRevenue).orElse(false)));
                    });
        });
    }
}
