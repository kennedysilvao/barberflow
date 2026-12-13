package br.com.barberflow.shared.web;

import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * Conferência das configurações no perfil {@code prod}. Erros que expõem usuários
 * (cookie sem Secure, links sem HTTPS) impedem a inicialização; integrações
 * opcionais ausentes só geram aviso. Nunca registra valores, só nomes.
 */
@Component
@Profile("prod")
public class ProductionReadiness implements InitializingBean {

    private static final Logger log = LoggerFactory.getLogger(ProductionReadiness.class);

    private final boolean secureCookie;
    private final String frontendUrl;
    private final String mailHost;
    private final String credentialsKey;
    private final String metaAppSecret;
    private final String webhookVerifyToken;

    public ProductionReadiness(@Value("${server.servlet.session.cookie.secure:true}") boolean secureCookie,
                               @Value("${app.frontend-url:}") String frontendUrl,
                               @Value("${spring.mail.host:}") String mailHost,
                               @Value("${app.security.credentials-key:}") String credentialsKey,
                               @Value("${app.whatsapp.app-secret:}") String metaAppSecret,
                               @Value("${app.whatsapp.webhook-verify-token:}") String webhookVerifyToken) {
        this.secureCookie = secureCookie;
        this.frontendUrl = frontendUrl;
        this.mailHost = mailHost;
        this.credentialsKey = credentialsKey;
        this.metaAppSecret = metaAppSecret;
        this.webhookVerifyToken = webhookVerifyToken;
    }

    @Override
    public void afterPropertiesSet() {
        List<String> errors = problems();
        warnings().forEach(w -> log.warn("Configuração de produção: {}", w));
        if (!errors.isEmpty()) {
            throw new IllegalStateException("Configuração inválida para produção: " + String.join("; ", errors));
        }
    }

    List<String> problems() {
        List<String> errors = new ArrayList<>();
        if (!secureCookie) {
            errors.add("APP_COOKIE_SECURE deve ser true (cookies só por HTTPS)");
        }
        if (frontendUrl == null || !frontendUrl.startsWith("https://")) {
            errors.add("APP_FRONTEND_URL deve começar com https:// (links enviados por e-mail)");
        }
        return errors;
    }

    List<String> warnings() {
        List<String> warnings = new ArrayList<>();
        if (mailHost == null || mailHost.isBlank() || mailHost.equals("localhost") || mailHost.equals("mailpit")) {
            warnings.add("MAIL_HOST aponta para um servidor de testes; e-mails de acesso não chegarão aos usuários");
        }
        if (credentialsKey == null || credentialsKey.isBlank()) {
            warnings.add("APP_CREDENTIALS_KEY vazia; não será possível conectar o WhatsApp");
        }
        if (metaAppSecret == null || metaAppSecret.isBlank() || webhookVerifyToken == null || webhookVerifyToken.isBlank()) {
            warnings.add("META_APP_SECRET ou META_WEBHOOK_VERIFY_TOKEN vazios; o webhook do WhatsApp ficará desativado");
        }
        return warnings;
    }
}
