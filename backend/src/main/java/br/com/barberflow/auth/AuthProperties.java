package br.com.barberflow.auth;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("app.security")
public record AuthProperties(Login login, PasswordReset passwordReset) {

    public record Login(int maxFailuresPerEmail, int maxFailuresPerIp, Duration window,
                        int lockoutThreshold, Duration lockoutDuration) {}

    /** {@code welcomeTokenTtl}: validade do link de primeira senha (barbearia cadastrada pela plataforma). */
    public record PasswordReset(Duration tokenTtl, int maxRequestsPerEmail, Duration window, Duration welcomeTokenTtl) {}
}
