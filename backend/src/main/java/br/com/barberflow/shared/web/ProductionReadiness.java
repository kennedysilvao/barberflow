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
 * (cookie sem Secure, links sem HTTPS) impedem a inicialização; configurações de
 * teste só geram aviso. Nunca registra valores, só nomes.
 */
@Component
@Profile("prod")
public class ProductionReadiness implements InitializingBean {

    private static final Logger log = LoggerFactory.getLogger(ProductionReadiness.class);

    private final boolean secureCookie;
    private final String frontendUrl;
    private final String mailHost;

    public ProductionReadiness(@Value("${server.servlet.session.cookie.secure:true}") boolean secureCookie,
                               @Value("${app.frontend-url:}") String frontendUrl,
                               @Value("${spring.mail.host:}") String mailHost) {
        this.secureCookie = secureCookie;
        this.frontendUrl = frontendUrl;
        this.mailHost = mailHost;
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
            warnings.add("MAIL_HOST aponta para um servidor de testes; e-mails de acesso e avisos de agendamento não chegarão");
        }
        return warnings;
    }
}
