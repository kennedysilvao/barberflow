package br.com.barberflow.auth.security;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Limite geral de requisições da API autenticada, por usuário. Folgado para o uso
 * normal das telas; existe para conter scripts e abuso de uma sessão roubada.
 */
@ConfigurationProperties("app.security.api-rate-limit")
public record ApiRateLimitProperties(int requestsPerUser, Duration window) {

    public ApiRateLimitProperties {
        if (requestsPerUser <= 0) {
            requestsPerUser = 600;
        }
        if (window == null || window.isZero() || window.isNegative()) {
            window = Duration.ofMinutes(1);
        }
    }
}
