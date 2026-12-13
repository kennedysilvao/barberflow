package br.com.barberflow.shared.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.assertThatNoException;

import org.junit.jupiter.api.Test;

class ProductionReadinessTest {

    @Test
    void insecureCookiesOrPlainHttpLinksStopTheStartup() {
        assertThatThrownBy(() -> new ProductionReadiness(false, "https://app.barberflow.com.br", "smtp.exemplo.com",
                "k", "s", "v").afterPropertiesSet()).hasMessageContaining("APP_COOKIE_SECURE");
        assertThatThrownBy(() -> new ProductionReadiness(true, "http://app.barberflow.com.br", "smtp.exemplo.com",
                "k", "s", "v").afterPropertiesSet()).hasMessageContaining("APP_FRONTEND_URL")
                .hasMessageNotContaining("app.barberflow.com.br");
    }

    @Test
    void missingOptionalIntegrationsOnlyWarn() {
        assertThatNoException().isThrownBy(() -> new ProductionReadiness(true, "https://app.barberflow.com.br",
                "mailpit", "", "", "").afterPropertiesSet());
        assertThat(new ProductionReadiness(true, "https://x", "mailpit", "", "", "").warnings()).hasSize(3);
        assertThat(new ProductionReadiness(true, "https://x", "smtp.exemplo.com", "k", "s", "v").warnings()).isEmpty();
    }
}
