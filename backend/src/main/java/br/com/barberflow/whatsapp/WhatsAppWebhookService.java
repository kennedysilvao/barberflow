package br.com.barberflow.whatsapp;

import br.com.barberflow.shared.error.ApiException;
import br.com.barberflow.shared.tenancy.TenantTransactions;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.text.Normalizer;
import java.time.Instant;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Webhooks da Cloud API.
 *
 * <ul>
 *   <li>Verificação da URL: a Meta envia {@code hub.verify_token}, que precisa
 *       ser igual ao configurado; a resposta é o {@code hub.challenge}.</li>
 *   <li>Eventos: aceitos somente com assinatura {@code X-Hub-Signature-256} válida
 *       (HMAC do corpo bruto com o App Secret). A barbearia é identificada pelo
 *       {@code phone_number_id} cadastrado, nunca por dados do remetente.</li>
 *   <li>Status de entrega atualizam o registro da mensagem; mensagens recebidas
 *       registram apenas o horário (janela de atendimento). O conteúdo não é guardado.</li>
 * </ul>
 * Webhooks repetidos ou fora de ordem são inofensivos: o status só avança.
 */
@Service
public class WhatsAppWebhookService {

    private static final Logger log = LoggerFactory.getLogger(WhatsAppWebhookService.class);
    private static final JsonMapper JSON = JsonMapper.shared();
    public static final int MAX_BODY_BYTES = 512 * 1024;

    private final WhatsAppProperties properties;
    private final WhatsAppDirectory directory;
    private final WhatsAppMessageRepository messages;
    private final WhatsAppConversationRepository conversations;
    private final TenantTransactions tx;
    private final ApplicationEventPublisher events;

    public WhatsAppWebhookService(WhatsAppProperties properties, WhatsAppDirectory directory,
                                  WhatsAppMessageRepository messages, WhatsAppConversationRepository conversations,
                                  TenantTransactions tx, ApplicationEventPublisher events) {
        this.events = events;
        this.properties = properties;
        this.directory = directory;
        this.messages = messages;
        this.conversations = conversations;
        this.tx = tx;
    }

    /** @return o desafio a devolver, se o token de verificação confere */
    public Optional<String> verify(String mode, String token, String challenge) {
        String expected = properties.webhookVerifyToken();
        if (expected == null || expected.isBlank() || token == null || !"subscribe".equals(mode)
                || challenge == null || !challenge.matches("[A-Za-z0-9_-]{1,128}")) {
            return Optional.empty();
        }
        boolean matches = MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8),
                token.getBytes(StandardCharsets.UTF_8));
        return matches ? Optional.of(challenge) : Optional.empty();
    }

    public void handle(byte[] body, String signature) {
        if (!properties.webhookConfigured()) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "WEBHOOK_NOT_CONFIGURED",
                    "Webhook do WhatsApp não configurado.");
        }
        if (body == null || body.length > MAX_BODY_BYTES) {
            throw new ApiException(HttpStatus.CONTENT_TOO_LARGE, "PAYLOAD_TOO_LARGE", "Conteúdo muito grande.");
        }
        if (!WebhookSignature.isValid(body, signature, properties.appSecret())) {
            throw ApiException.unauthorized("INVALID_SIGNATURE", "Assinatura inválida.");
        }
        JsonNode root;
        try {
            root = JSON.readTree(body);
        } catch (RuntimeException e) {
            log.warn("Webhook do WhatsApp com JSON inválido ignorado");
            return;
        }
        if (!"whatsapp_business_account".equals(root.path("object").asString(""))) {
            return;
        }
        for (JsonNode entry : root.path("entry")) {
            for (JsonNode change : entry.path("changes")) {
                if ("messages".equals(change.path("field").asString(""))) {
                    process(change.path("value"));
                }
            }
        }
    }

    private void process(JsonNode value) {
        String phoneNumberId = value.path("metadata").path("phone_number_id").asString("");
        Optional<UUID> tenant = directory.tenantForPhoneNumber(phoneNumberId);
        if (tenant.isEmpty()) {
            log.info("Webhook do WhatsApp para número não conectado ignorado");
            return;
        }
        tx.inTenant(tenant.get(), () -> {
            for (JsonNode status : value.path("statuses")) {
                applyStatus(status);
            }
            for (JsonNode inbound : value.path("messages")) {
                recordInbound(inbound);
            }
            return null;
        });
    }

    private void applyStatus(JsonNode status) {
        MessageStatus next = MessageStatus.fromWebhook(status.path("status").asString(""));
        String wamid = status.path("id").asString("");
        if (next == null || wamid.isBlank() || wamid.length() > 128) {
            return;
        }
        Instant at = timestamp(status.path("timestamp"));
        JsonNode error = status.path("errors").path(0);
        Integer code = error.path("code").isNumber() ? error.path("code").asInt() : null;
        String title = error.path("title").asString(null);
        messages.findByWamid(wamid).ifPresent(m -> m.applyWebhookStatus(next, at, code, title));
    }

    private void recordInbound(JsonNode inbound) {
        String from = inbound.path("from").asString("");
        if (!from.matches("[0-9]{8,15}")) {
            return;
        }
        Instant at = timestamp(inbound.path("timestamp"));
        conversations.findByPhone(from).ifPresentOrElse(c -> c.inbound(at),
                () -> conversations.save(new WhatsAppConversation(from, at)));
        if (isOptOut(inbound)) {
            events.publishEvent(new WhatsAppOptOutReceived(from));
        }
    }

    /** Palavras de descadastro aceitas (comparadas sem acento e sem diferenciar maiúsculas). */
    static final Set<String> OPT_OUT_WORDS = Set.of("SAIR", "PARAR", "STOP", "DESCADASTRAR", "PARAR DE RECEBER", "CANCELAR MENSAGENS");

    /** O texto é lido só em memória para reconhecer o pedido; nunca é gravado. */
    static boolean isOptOut(JsonNode inbound) {
        // Texto digitado ou botão de resposta rápida do modelo (ex.: "Parar de receber" -> "PARAR").
        String body = switch (inbound.path("type").asString("")) {
            case "text" -> inbound.path("text").path("body").asString("");
            case "button" -> inbound.path("button").path("text").asString("");
            case "interactive" -> inbound.path("interactive").path("button_reply").path("title").asString("");
            default -> "";
        };
        if (body.isBlank() || body.length() > 40) {
            return false;
        }
        String normalized = Normalizer.normalize(body.trim(), Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "").replaceAll("[^A-Za-z ]", "").replaceAll("\\s+", " ")
                .trim().toUpperCase(Locale.ROOT);
        return OPT_OUT_WORDS.contains(normalized);
    }

    /** Timestamps da Meta são segundos Unix em texto; inválido = agora. */
    private static Instant timestamp(JsonNode node) {
        try {
            long seconds = Long.parseLong(node.asString(""));
            return Instant.ofEpochSecond(seconds);
        } catch (NumberFormatException e) {
            return Instant.now();
        }
    }
}
