package br.com.barberflow.auth.security;

import static org.assertj.core.api.Assertions.assertThat;

import br.com.barberflow.shared.ratelimit.AttemptLimiter;
import br.com.barberflow.support.ApiClient;
import br.com.barberflow.support.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.TestPropertySource;

/** O limite geral por usuário vale na cadeia real de filtros (depois da validação da sessão). */
// Janela longa: com a recarga gradual do token bucket, o teste não depende do relógio.
@TestPropertySource(properties = "app.security.api-rate-limit.window=1000d")
class ApiRateLimitIntegrationTest extends IntegrationTest {

    @Autowired
    private AttemptLimiter limiter;

    @Autowired
    private ApiRateLimitProperties properties;

    @Test
    void anAuthenticatedUserOverTheBudgetGets429AndOthersAreUnaffected() {
        RegisteredTenant limited = registerTenant();
        RegisteredTenant other = registerTenant();
        assertThat(limited.owner().get("/api/me").status()).isEqualTo(200);

        // Esgota o orçamento do usuário no mesmo limitador usado pelo filtro.
        String key = "api:user:" + limited.ownerUserId();
        while (limiter.tryConsume(key, properties.requestsPerUser(), properties.window())) {
            // consome
        }

        ApiClient.Response blocked = limited.owner().get("/api/me");
        assertThat(blocked.status()).isEqualTo(429);
        assertThat(blocked.code()).isEqualTo("TOO_MANY_REQUESTS");
        assertThat(blocked.headers().firstValue("Retry-After")).contains(
                String.valueOf(properties.window().toSeconds()));

        assertThat(other.owner().get("/api/me").status()).isEqualTo(200);
        limiter.reset(key);
        assertThat(limited.owner().get("/api/me").status()).isEqualTo(200);
    }
}
