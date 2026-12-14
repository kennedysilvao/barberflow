package br.com.barberflow.shared.web;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Backend hospedado separado do frontend (ex.: Netlify → Render), sem rede interna.
 *
 * <p>Com {@code APP_PROXY_SECRET} definido, toda requisição precisa trazer o segredo no
 * header {@value #SECRET_HEADER}, que só o proxy do Next.js conhece: o backend deixa de
 * atender chamadas diretas da internet (exceto o health check da hospedagem). Nesse
 * modo, o IP do cliente vem do header {@value #CLIENT_IP_HEADER}, preenchido pelo proxy
 * com o IP que a hospedagem do frontend garante; sem isso, todos os usuários teriam o IP
 * do servidor do frontend e os limites por IP valeriam para todos juntos.
 *
 * <p>Sem o segredo (servidor único atrás do Caddy), o filtro não faz nada.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class TrustedProxyFilter extends OncePerRequestFilter {

    public static final String SECRET_HEADER = "X-BF-Proxy-Secret";
    public static final String CLIENT_IP_HEADER = "X-BF-Client-IP";
    private static final int MIN_SECRET_LENGTH = 32;
    private static final Pattern IP_LITERAL = Pattern.compile("[0-9A-Fa-f.:]{2,45}");

    private final byte[] secret;

    public TrustedProxyFilter(@Value("${app.security.proxy-secret:}") String secret) {
        if (secret != null && !secret.isBlank() && secret.length() < MIN_SECRET_LENGTH) {
            throw new IllegalStateException("APP_PROXY_SECRET deve ter pelo menos " + MIN_SECRET_LENGTH + " caracteres");
        }
        this.secret = secret == null || secret.isBlank() ? null : secret.getBytes(StandardCharsets.UTF_8);
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        if (secret == null) {
            return true;
        }
        String path = request.getRequestURI();
        return path.equals("/actuator/health") || path.startsWith("/actuator/health/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String provided = request.getHeader(SECRET_HEADER);
        if (provided == null || !MessageDigest.isEqual(secret, provided.getBytes(StandardCharsets.UTF_8))) {
            // Mesma resposta de uma rota inexistente: não revela que há um backend aqui.
            response.setStatus(HttpServletResponse.SC_NOT_FOUND);
            return;
        }
        String clientIp = request.getHeader(CLIENT_IP_HEADER);
        if (clientIp != null && IP_LITERAL.matcher(clientIp.strip()).matches()) {
            chain.doFilter(new ClientIpRequest(request, clientIp.strip()), response);
        } else {
            chain.doFilter(request, response);
        }
    }

    private static final class ClientIpRequest extends HttpServletRequestWrapper {
        private final String clientIp;

        ClientIpRequest(HttpServletRequest request, String clientIp) {
            super(request);
            this.clientIp = clientIp;
        }

        @Override
        public String getRemoteAddr() {
            return clientIp;
        }

        @Override
        public String getRemoteHost() {
            return clientIp;
        }
    }
}
