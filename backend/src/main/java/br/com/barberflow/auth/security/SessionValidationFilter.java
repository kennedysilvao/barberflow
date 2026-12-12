package br.com.barberflow.auth.security;

import br.com.barberflow.shared.security.AuthenticatedUser;
import br.com.barberflow.shared.tenancy.TenantContext;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import java.util.Optional;
import org.slf4j.MDC;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Para requisições autenticadas: revalida a sessão no banco, recalcula as
 * permissões e define o {@link TenantContext} a partir da SESSÃO, nunca de dados
 * enviados pelo cliente. Sessões inválidas (usuário/barbearia bloqueados) são
 * encerradas.
 *
 * <p>Não é um {@code @Component} para não ser registrado duas vezes (servlet + segurança).
 */
public class SessionValidationFilter extends OncePerRequestFilter {

    private final SessionStateLoader loader;

    public SessionValidationFilter(SessionStateLoader loader) {
        this.loader = loader;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof AuthenticatedUser principal) {
            Optional<SessionStateLoader.SessionState> fresh = loader.refresh(principal);
            if (fresh.isEmpty()) {
                HttpSession session = request.getSession(false);
                if (session != null) {
                    session.invalidate();
                }
                SecurityContextHolder.clearContext();
            } else {
                AuthenticatedUser user = fresh.get().user();
                SecurityContext context = SecurityContextHolder.createEmptyContext();
                context.setAuthentication(AuthTokens.of(user, fresh.get().permissions()));
                SecurityContextHolder.setContext(context);
                if (user.tenantId() != null) {
                    TenantContext.enterTenant(user.tenantId());
                    MDC.put("tenantId", user.tenantId().toString());
                }
                MDC.put("userId", user.userId().toString());
            }
        }
        try {
            chain.doFilter(request, response);
        } finally {
            TenantContext.clear();
            MDC.remove("tenantId");
            MDC.remove("userId");
        }
    }
}
