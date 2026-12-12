package br.com.barberflow.auth.security;

import br.com.barberflow.shared.security.AuthenticatedUser;
import br.com.barberflow.user.TenantRole;
import java.util.ArrayList;
import java.util.List;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

/** Monta o {@link Authentication} (com authorities) a partir do usuário autenticado. */
public final class AuthTokens {

    private AuthTokens() {}

    public static Authentication of(AuthenticatedUser user) {
        List<GrantedAuthority> authorities = new ArrayList<>();
        if (user.superAdmin()) {
            authorities.add(new SimpleGrantedAuthority("ROLE_SUPER_ADMIN"));
        }
        if (user.tenantRole() != null) {
            TenantRole role = TenantRole.valueOf(user.tenantRole());
            authorities.add(new SimpleGrantedAuthority("ROLE_" + role.name()));
            Permission.forRole(role).forEach(p -> authorities.add(new SimpleGrantedAuthority(p.name())));
        }
        return UsernamePasswordAuthenticationToken.authenticated(user, null, authorities);
    }
}
