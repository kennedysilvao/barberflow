package br.com.barberflow.shared.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.assertThatNoException;

import org.junit.jupiter.api.Test;

class ProductionReadinessTest {

    @Test
    void insecureCookiesOrPlainHttpLinksStopTheStartup() {
        assertThatThrownBy(() -> new ProductionReadiness(false, "https://app.barberflow.com.br", "smtp.exemplo.com")
                .afterPropertiesSet()).hasMessageContaining("APP_COOKIE_SECURE");
        assertThatThrownBy(() -> new ProductionReadiness(true, "http://app.barberflow.com.br", "smtp.exemplo.com")
                .afterPropertiesSet()).hasMessageContaining("APP_FRONTEND_URL")
                .hasMessageNotContaining("app.barberflow.com.br");
    }

    @Test
    void testMailServerOnlyWarns() {
        assertThatNoException().isThrownBy(() -> new ProductionReadiness(true, "https://app.barberflow.com.br",
                "mailpit").afterPropertiesSet());
        assertThat(new ProductionReadiness(true, "https://x", "mailpit").warnings()).hasSize(1);
        assertThat(new ProductionReadiness(true, "https://x", "smtp.exemplo.com").warnings()).isEmpty();
    }
}
