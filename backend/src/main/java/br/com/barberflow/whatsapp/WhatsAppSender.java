package br.com.barberflow.whatsapp;

import br.com.barberflow.shared.crypto.SecretCipher;
import br.com.barberflow.shared.tenancy.TenantTransactions;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Envia uma mensagem de modelo e registra o resultado.
 *
 * <p><b>Fora de uso:</b> desde a troca para e-mail, a fila de notificações não envia
 * mais pelo WhatsApp. Mantido (com a integração) para uma eventual volta do canal.
 *
 * <p>A chamada à Meta acontece FORA de transação: lê a configuração (transação
 * curta), chama a API e grava o resultado (outra transação curta). Assim, uma Meta
 * lenta não segura conexões do banco nem a transação de quem agendou.
 */
@Component
public class WhatsAppSender {

    private static final Logger log = LoggerFactory.getLogger(WhatsAppSender.class);

    /** Mensagem a enviar. {@code referenceId} identifica a notificação (idempotência do registro). */
    public record OutgoingMessage(UUID referenceId, TemplatePurpose purpose, UUID customerId, UUID appointmentId,
                                  String to, List<String> parameters) {
        @Override
        public String toString() {
            return "OutgoingMessage[" + referenceId + ", " + purpose + "]"; // sem telefone nem dados do cliente
        }
    }

    public enum Outcome {
        /** Aceita pela Meta. */
        ACCEPTED,
        /** Falha temporária: tentar de novo mais tarde. */
        RETRY,
        /** Falha definitiva: não repetir. */
        FAILED,
        /** Integração indisponível (não validada, token recusado): aguardar sem gastar tentativas. */
        NOT_READY
    }

    public record SendResult(Outcome outcome, String detail) {}

    private record Prepared(String phoneNumberId, String token, String templateName, String language) {
        @Override
        public String toString() {
            return "Prepared[" + phoneNumberId + ", " + templateName + "]"; // nunca o token
        }
    }

    private final TenantTransactions tx;
    private final WhatsAppIntegrationRepository integrations;
    private final WhatsAppMessageRepository messages;
    private final WhatsAppService whatsApp;
    private final MetaCloudApiClient client;
    private final SecretCipher cipher;
    private final Clock clock;

    public WhatsAppSender(TenantTransactions tx, WhatsAppIntegrationRepository integrations,
                          WhatsAppMessageRepository messages, WhatsAppService whatsApp, MetaCloudApiClient client,
                          SecretCipher cipher, Clock clock) {
        this.tx = tx;
        this.integrations = integrations;
        this.messages = messages;
        this.whatsApp = whatsApp;
        this.client = client;
        this.cipher = cipher;
        this.clock = clock;
    }

    /**
     * @param lastAttempt se verdadeiro, uma falha temporária vira falha definitiva no registro
     */
    public SendResult send(UUID tenantId, OutgoingMessage message, boolean lastAttempt) {
        Prepared prepared = tx.inTenant(tenantId, () -> prepare(tenantId, message));
        if (prepared == null) {
            return new SendResult(Outcome.NOT_READY, "Integração com o WhatsApp indisponível");
        }
        try {
            String wamid = client.sendTemplate(prepared.phoneNumberId(), prepared.token(), message.to(),
                    prepared.templateName(), prepared.language(), message.parameters());
            tx.inTenant(tenantId, () -> {
                row(message, prepared).accepted(prepared.templateName(), prepared.language(), wamid, clock.instant());
                return null;
            });
            return new SendResult(Outcome.ACCEPTED, null);
        } catch (MetaApiException e) {
            return failed(tenantId, message, prepared, e, lastAttempt);
        }
    }

    private Prepared prepare(UUID tenantId, OutgoingMessage message) {
        WhatsAppIntegration integration = integrations.findFirstBy().orElse(null);
        if (integration == null || integration.getStatus() != IntegrationStatus.CONNECTED || !cipher.isAvailable()) {
            return null;
        }
        WhatsAppService.TemplateView template = whatsApp.template(message.purpose());
        String token = cipher.decrypt(integration.getAccessTokenEncrypted(), WhatsAppConnector.tokenContext(tenantId));
        return new Prepared(integration.getPhoneNumberId(), token, template.name(), template.language());
    }

    private SendResult failed(UUID tenantId, OutgoingMessage message, Prepared prepared, MetaApiException e,
                              boolean lastAttempt) {
        MetaApiException.Kind kind = e.kind();
        boolean definitive = kind == MetaApiException.Kind.PERMANENT
                || (lastAttempt && kind != MetaApiException.Kind.AUTH);
        Instant now = clock.instant();
        log.warn("Envio WhatsApp falhou: tenant={} referencia={} tipo={} http={} codigo={}",
                tenantId, message.referenceId(), kind, e.httpStatus(), e.code());
        tx.inTenant(tenantId, () -> {
            row(message, prepared).attemptFailed(prepared.templateName(), prepared.language(), e.code(), e.title(), definitive,
                    now);
            if (kind == MetaApiException.Kind.AUTH) {
                integrations.findFirstBy().ifPresent(i -> i.markError(
                        "A Meta recusou o token de acesso (inválido, expirado ou sem permissão).", now));
            }
            return null;
        });
        String detail = WhatsAppMessage.truncate(e.title() != null ? e.title() : e.getMessage());
        if (kind == MetaApiException.Kind.AUTH) {
            return new SendResult(Outcome.NOT_READY, detail);
        }
        return new SendResult(definitive ? Outcome.FAILED : Outcome.RETRY, detail);
    }

    private WhatsAppMessage row(OutgoingMessage message, Prepared prepared) {
        return messages.findByReferenceId(message.referenceId()).orElseGet(() -> messages.save(
                new WhatsAppMessage(message.referenceId(), message.purpose(), message.customerId(),
                        message.appointmentId(), prepared.templateName(), prepared.language())));
    }
}
