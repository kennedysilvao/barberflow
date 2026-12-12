package br.com.barberflow.auth.security;

import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.springframework.http.MediaType;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.csrf.CsrfException;

/** Respostas 401/403 da camada de segurança no mesmo formato (Problem Details) da API. */
final class JsonSecurityHandlers {

    private JsonSecurityHandlers() {}

    static AuthenticationEntryPoint entryPoint() {
        return (request, response, ex) ->
                write(response, 401, "UNAUTHENTICATED", "Faça login para continuar.");
    }

    static AccessDeniedHandler accessDenied() {
        return (request, response, ex) -> {
            if (ex instanceof CsrfException) {
                write(response, 403, "CSRF_INVALID", "Sessão de segurança expirada. Tente novamente.");
            } else {
                write(response, 403, "FORBIDDEN", "Você não tem permissão para esta operação.");
            }
        };
    }

    /** As mensagens são constantes (sem entrada do usuário), por isso não há risco de injeção no JSON. */
    private static void write(HttpServletResponse response, int status, String code, String detail) throws IOException {
        response.setStatus(status);
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.getWriter().write("{\"type\":\"about:blank\",\"status\":" + status
                + ",\"code\":\"" + code + "\",\"detail\":\"" + detail + "\"}");
    }
}
