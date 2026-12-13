package br.com.barberflow.whatsapp;

import br.com.barberflow.audit.AuditService;
import br.com.barberflow.shared.crypto.SecretCipher;
import br.com.barberflow.shared.error.ApiException;
import br.com.barberflow.shared.tenancy.TenantTransactions;
import java.time.Clock;
import java.time.Instant;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/**
 * Conexão de uma barbearia à Cloud API: gravação das credenciais (token
 * criptografado), validação na Meta e verificação dos modelos.
 *
 * <p>No MVP é usado pelo SUPER_ADMIN (configuração assistida). O mesmo fluxo
 * {@link #configure} → {@link #validate} servirá ao Embedded Signup da Meta, que
 * entrega os mesmos três dados (Phone Number ID, WABA ID e token).
 *
 * <p>Chamadas à Meta ficam fora de transação; leituras e gravações usam transações
 * curtas no contexto da barbearia.
 */
@Component
public class WhatsAppConnector {

    /** Credenciais decifradas; existem só em memória durante a chamada. */
    private record Credentials(String phoneNumberId, String businessAccountId, String token) {
        @Override
        public String toString() {
            return "Credentials[" + phoneNumberId + "]";
        }
    }

    private final TenantTransactions tx;
    private final WhatsAppIntegrationRepository integrations;
    private final WhatsAppService whatsApp;
    private final MetaCloudApiClient client;
    private final SecretCipher cipher;
    private final AuditService audit;
    private final Clock clock;

    public WhatsAppConnector(TenantTransactions tx, WhatsAppIntegrationRepository integrations,
                             WhatsAppService whatsApp, MetaCloudApiClient client, SecretCipher cipher,
                             AuditService audit, Clock clock) {
        this.tx = tx;
        this.integrations = integrations;
        this.whatsApp = whatsApp;
        this.client = client;
        this.cipher = cipher;
        this.audit = audit;
        this.clock = clock;
    }

    /** Contexto (AAD) da criptografia: o token só decifra na linha da própria barbearia. */
    static String tokenContext(UUID tenantId) {
        return "whatsapp-token:" + tenantId;
    }

    /**
     * Grava as credenciais e já valida na Meta. {@code accessToken} vazio mantém o
     * token atual (para corrigir só os IDs).
     */
    public void configure(UUID tenantId, String phoneNumberId, String businessAccountId, String accessToken) {
        if (!cipher.isAvailable()) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "ENCRYPTION_NOT_CONFIGURED",
                    "A chave de criptografia de credenciais não está configurada no servidor.");
        }
        Instant now = clock.instant();
        byte[] token = accessToken == null || accessToken.isBlank() ? null
                : cipher.encrypt(accessToken.trim(), tokenContext(tenantId));
        try {
            tx.inTenant(tenantId, () -> {
                Optional<WhatsAppIntegration> existing = integrations.findFirstBy();
                if (existing.isEmpty() || !existing.get().hasCredentials()) {
                    if (token == null) {
                        throw ApiException.unprocessable("TOKEN_REQUIRED", "Informe o access token.");
                    }
                }
                WhatsAppIntegration integration;
                if (existing.isPresent()) {
                    integration = existing.get();
                    integration.configure(phoneNumberId, businessAccountId, token, now);
                } else {
                    integration = integrations.save(WhatsAppIntegration.create(phoneNumberId, businessAccountId,
                            token, now));
                }
                integrations.flush();
                audit.record("WHATSAPP_CONFIGURED", "whatsapp_integration", integration.getId(),
                        Map.of("phoneNumberId", phoneNumberId, "tokenChanged", token != null));
                return null;
            });
        } catch (DataIntegrityViolationException e) {
            throw ApiException.conflict("PHONE_NUMBER_IN_USE",
                    "Este Phone Number ID já está conectado a outra barbearia.");
        }
        validate(tenantId);
    }

    /**
     * Valida as credenciais na Meta: o número existe e o token o acessa, o número
     * pertence à conta (WABA) e os modelos configurados existem.
     */
    public void validate(UUID tenantId) {
        Credentials credentials = credentials(tenantId)
                .orElseThrow(() -> ApiException.unprocessable("WHATSAPP_NOT_CONFIGURED",
                        "A integração com o WhatsApp não está configurada."));
        Instant now = clock.instant();
        MetaCloudApiClient.PhoneNumberInfo info;
        List<MetaCloudApiClient.TemplateInfo> found;
        String error = null;
        try {
            info = client.phoneNumber(credentials.phoneNumberId(), credentials.token());
            List<String> numbers = client.phoneNumberIds(credentials.businessAccountId(), credentials.token());
            if (!numbers.contains(credentials.phoneNumberId())) {
                error = "O Phone Number ID informado não pertence a esta conta do WhatsApp Business (WABA).";
            }
            found = error == null ? client.templates(credentials.businessAccountId(), credentials.token()) : List.of();
        } catch (MetaApiException e) {
            info = null;
            found = List.of();
            error = describe(e);
        }
        String finalError = error;
        MetaCloudApiClient.PhoneNumberInfo finalInfo = info;
        List<MetaCloudApiClient.TemplateInfo> finalFound = found;
        tx.inTenant(tenantId, () -> {
            WhatsAppIntegration integration = integrations.findFirstBy().orElseThrow();
            if (finalError == null) {
                integration.markConnected(finalInfo.displayPhoneNumber(), finalInfo.verifiedName(), now);
                whatsApp.recordTemplateStatuses(templateStatuses(finalFound), now);
            } else {
                integration.markError(finalError, now);
            }
            audit.record("WHATSAPP_VALIDATED", "whatsapp_integration", integration.getId(),
                    Map.of("status", integration.getStatus().name()));
            return null;
        });
    }

    /** Atualiza o status dos modelos configurados (usa o token guardado). */
    public void checkTemplates(UUID tenantId) {
        Credentials credentials = credentials(tenantId)
                .orElseThrow(() -> ApiException.unprocessable("WHATSAPP_NOT_CONFIGURED",
                        "A integração com o WhatsApp não está configurada."));
        List<MetaCloudApiClient.TemplateInfo> found;
        try {
            found = client.templates(credentials.businessAccountId(), credentials.token());
        } catch (MetaApiException e) {
            throw ApiException.unprocessable("META_REQUEST_FAILED", describe(e));
        }
        Instant now = clock.instant();
        tx.inTenant(tenantId, () -> {
            whatsApp.recordTemplateStatuses(templateStatuses(found), now);
            return null;
        });
    }

    public void disconnect(UUID tenantId) {
        tx.inTenant(tenantId, () -> {
            WhatsAppIntegration integration = integrations.findFirstBy()
                    .filter(WhatsAppIntegration::hasCredentials)
                    .orElseThrow(() -> ApiException.unprocessable("WHATSAPP_NOT_CONFIGURED",
                            "A integração com o WhatsApp não está configurada."));
            integration.disconnect();
            audit.record("WHATSAPP_DISCONNECTED", "whatsapp_integration", integration.getId(), null);
            return null;
        });
    }

    private Optional<Credentials> credentials(UUID tenantId) {
        if (!cipher.isAvailable()) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "ENCRYPTION_NOT_CONFIGURED",
                    "A chave de criptografia de credenciais não está configurada no servidor.");
        }
        return tx.inTenant(tenantId, () -> integrations.findFirstBy()
                .filter(WhatsAppIntegration::hasCredentials)
                .map(i -> new Credentials(i.getPhoneNumberId(), i.getBusinessAccountId(),
                        cipher.decrypt(i.getAccessTokenEncrypted(), tokenContext(tenantId)))));
    }

    /** Status de cada modelo configurado: o da Meta, ou NOT_FOUND se não existir com esse nome e idioma. */
    private Map<TemplatePurpose, String> templateStatuses(List<MetaCloudApiClient.TemplateInfo> found) {
        Map<TemplatePurpose, String> result = new EnumMap<>(TemplatePurpose.class);
        for (WhatsAppService.TemplateView template : whatsApp.templates()) {
            String status = found.stream()
                    .filter(t -> template.name().equals(t.name()) && template.language().equals(t.language()))
                    .map(t -> t.status() != null && t.status().matches("[A-Z_]{1,30}") ? t.status() : "UNKNOWN")
                    .findFirst().orElse("NOT_FOUND");
            result.put(template.purpose(), status);
        }
        return result;
    }

    /** Mensagem segura para exibir (sem token; texto da Meta resumido). */
    static String describe(MetaApiException e) {
        return switch (e.kind()) {
            case AUTH -> "A Meta recusou o token de acesso (inválido, expirado ou sem permissão).";
            case RATE_LIMIT -> "Limite de requisições da Meta atingido. Tente novamente em alguns minutos.";
            case TEMPORARY -> e.httpStatus() == 0
                    ? "Não foi possível falar com a Meta. Tente novamente."
                    : "A Meta está temporariamente indisponível. Tente novamente.";
            case PERMANENT -> WhatsAppMessage.truncate("A Meta recusou a solicitação"
                    + (e.title() != null ? ": " + e.title() : "."));
        };
    }
}
