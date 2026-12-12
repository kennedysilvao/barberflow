package br.com.barberflow.auth.security;

import br.com.barberflow.shared.security.AuthenticatedUser;
import br.com.barberflow.user.TenantRole;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

/** Monta o {@link Authentication} (com authorities) a partir do usuário autenticado. */
public final class AuthTokens {

    private AuthTokens() {}

    /** Authorities com as permissões padrão do perfil (usado ao iniciar a sessão). */
    public static Authentication of(AuthenticatedUser user) {
        Set<Permission> permissions = user.tenantRole() == null ? Set.of()
                : Permission.forRole(TenantRole.valueOf(user.tenantRole()));
        return of(user, permissions);
    }

    /** Authorities com as permissões efetivas, recalculadas a cada requisição. */
    public static Authentication of(AuthenticatedUser user, Set<Permission> permissions) {
        List<GrantedAuthority> authorities = new ArrayList<>();
        if (user.superAdmin()) {
            authorities.add(new SimpleGrantedAuthority("ROLE_SUPER_ADMIN"));
        }
        if (user.tenantRole() != null) {
            TenantRole role = TenantRole.valueOf(user.tenantRole());
            authorities.add(new SimpleGrantedAuthority("ROLE_" + role.name()));
            permissions.forEach(p -> authorities.add(new SimpleGrantedAuthority(p.name())));
        }
        return UsernamePasswordAuthenticationToken.authenticated(user, null, authorities);
    }
}
