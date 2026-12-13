package br.com.barberflow.auth.security;

import br.com.barberflow.shared.ratelimit.AttemptLimiter;
import br.com.barberflow.shared.security.AuthenticatedUser;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Limite de requisições por usuário autenticado (todas as rotas da API). Rotas
 * públicas e de login têm limites próprios, por IP, e não passam por aqui.
 *
 * <p>Roda depois do {@link SessionValidationFilter}: só conta sessões válidas.
 */
public class ApiRateLimitFilter extends OncePerRequestFilter {

    private final AttemptLimiter limiter;
    private final ApiRateLimitProperties properties;

    public ApiRateLimitFilter(AttemptLimiter limiter, ApiRateLimitProperties properties) {
        this.limiter = limiter;
        this.properties = properties;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof AuthenticatedUser user
                && !limiter.tryConsume("api:user:" + user.userId(), properties.requestsPerUser(), properties.window())) {
            response.setHeader("Retry-After", String.valueOf(properties.window().toSeconds()));
            JsonSecurityHandlers.write(response, 429, "TOO_MANY_REQUESTS",
                    "Muitas requisições em pouco tempo. Aguarde um instante e tente novamente.");
            return;
        }
        chain.doFilter(request, response);
    }
}
