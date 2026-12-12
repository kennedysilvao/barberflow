package br.com.barberflow.auth.security;

import br.com.barberflow.shared.security.AuthenticatedUser;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.stereotype.Component;

/**
 * Inicia a sessão autenticada após login/cadastro:
 * troca o ID da sessão (proteção contra fixação de sessão), grava o contexto de
 * segurança e gera um novo token CSRF.
 */
@Component
public class SessionEstablisher {

    private final HttpSessionSecurityContextRepository contextRepository;
    private final CookieCsrfTokenRepository csrfTokenRepository;

    public SessionEstablisher(HttpSessionSecurityContextRepository contextRepository,
                              CookieCsrfTokenRepository csrfTokenRepository) {
        this.contextRepository = contextRepository;
        this.csrfTokenRepository = csrfTokenRepository;
    }

    public void establish(AuthenticatedUser user, HttpServletRequest request, HttpServletResponse response) {
        if (request.getSession(false) != null) {
            request.changeSessionId();
        }
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(AuthTokens.of(user));
        SecurityContextHolder.setContext(context);
        contextRepository.saveContext(context, request, response);

        CsrfToken newToken = csrfTokenRepository.generateToken(request);
        csrfTokenRepository.saveToken(newToken, request, response);
    }
}
