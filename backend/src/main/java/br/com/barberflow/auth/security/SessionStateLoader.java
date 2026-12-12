package br.com.barberflow.auth.security;

import br.com.barberflow.shared.security.AuthenticatedUser;
import br.com.barberflow.shared.tenancy.SystemAccess;
import br.com.barberflow.shared.tenancy.TenantTransactions;
import br.com.barberflow.tenant.Tenant;
import br.com.barberflow.tenant.TenantRepository;
import br.com.barberflow.user.TenantUserRepository;
import br.com.barberflow.user.User;
import br.com.barberflow.user.UserRepository;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * Revalida a sessão a cada requisição: usuário ativo, vínculo ativo, barbearia ativa
 * e perfil atual. Assim, bloqueios e mudanças de perfil valem imediatamente.
 */
@Component
@SystemAccess("Valida o vínculo do usuário com a barbearia antes de o contexto de tenant existir.")
public class SessionStateLoader {

    private final TenantTransactions tx;
    private final UserRepository users;
    private final TenantUserRepository memberships;
    private final TenantRepository tenants;

    public SessionStateLoader(TenantTransactions tx, UserRepository users,
                              TenantUserRepository memberships, TenantRepository tenants) {
        this.tx = tx;
        this.users = users;
        this.memberships = memberships;
        this.tenants = tenants;
    }

    /** @return o usuário com perfil atualizado, ou vazio se a sessão não é mais válida. */
    public Optional<AuthenticatedUser> refresh(AuthenticatedUser principal) {
        return tx.inSystem(() -> {
            Optional<User> user = users.findById(principal.userId()).filter(User::isActive);
            if (user.isEmpty()) {
                return Optional.empty();
            }
            if (principal.tenantId() == null) {
                return user.get().isSuperAdmin() ? Optional.of(principal.withTenantRole(null)) : Optional.empty();
            }
            return memberships.findMembership(principal.membershipId(), principal.userId())
                    .filter(m -> m.isActive() && m.getTenantId().equals(principal.tenantId()))
                    .filter(m -> tenants.findById(m.getTenantId()).map(Tenant::isActive).orElse(false))
                    .map(m -> principal.withTenantRole(m.getRole().name()));
        });
    }
}
