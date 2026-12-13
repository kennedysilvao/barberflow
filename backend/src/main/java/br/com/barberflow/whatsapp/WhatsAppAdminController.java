package br.com.barberflow.whatsapp;

import br.com.barberflow.shared.error.ApiException;
import br.com.barberflow.shared.tenancy.TenantTransactions;
import br.com.barberflow.tenant.TenantDirectory;
import br.com.barberflow.tenant.TenantDirectory.TenantSummary;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Configuração assistida do WhatsApp pela equipe da plataforma (SUPER_ADMIN).
 * O ID da barbearia vem do caminho porque o SUPER_ADMIN não pertence a nenhuma;
 * o acesso é restrito ao perfil de plataforma. O token é somente de escrita.
 */
@RestController
@RequestMapping("/api/admin/whatsapp")
@Tag(name = "Plataforma: WhatsApp")
@PreAuthorize("hasRole('SUPER_ADMIN')")
public class WhatsAppAdminController {

    private static final Duration FAILURE_WINDOW = Duration.ofDays(7);

    private final TenantDirectory tenants;
    private final WhatsAppDirectory directory;
    private final WhatsAppConnector connector;
    private final WhatsAppService whatsApp;
    private final WhatsAppProperties properties;
    private final TenantTransactions tx;
    private final Clock clock;

    public WhatsAppAdminController(TenantDirectory tenants, WhatsAppDirectory directory, WhatsAppConnector connector,
                                   WhatsAppService whatsApp, WhatsAppProperties properties, TenantTransactions tx,
                                   Clock clock) {
        this.tenants = tenants;
        this.directory = directory;
        this.connector = connector;
        this.whatsApp = whatsApp;
        this.properties = properties;
        this.tx = tx;
        this.clock = clock;
    }

    @GetMapping
    @Operation(summary = "Barbearias com a situação do WhatsApp e falhas dos últimos 7 dias")
    public List<TenantRow> list(@RequestParam(required = false) String q) {
        List<TenantSummary> found = tenants.search(q, 50);
        List<UUID> ids = found.stream().map(TenantSummary::id).toList();
        Map<UUID, WhatsAppDirectory.IntegrationSummary> summaries = directory.summaries(ids);
        Map<UUID, Long> failures = directory.failureCounts(ids, clock.instant().minus(FAILURE_WINDOW));
        return found.stream().map(t -> {
            WhatsAppDirectory.IntegrationSummary s = summaries.get(t.id());
            String status = s == null || s.status() == IntegrationStatus.DISCONNECTED ? "NOT_CONFIGURED" : s.status().name();
            return new TenantRow(t.id(), t.tradeName(), t.slug(), t.active(), status,
                    s == null ? null : s.displayPhoneNumber(), failures.getOrDefault(t.id(), 0L));
        }).toList();
    }

    @GetMapping("/{tenantId}")
    @Operation(summary = "Configuração do WhatsApp de uma barbearia (sem o token)")
    public AdminDetail get(@PathVariable UUID tenantId) {
        TenantSummary tenant = tenants.find(tenantId).orElseThrow(() -> ApiException.notFound("Barbearia"));
        Instant since = clock.instant().minus(FAILURE_WINDOW);
        return tx.inTenant(tenantId, () -> {
            IntegrationView integration = whatsApp.integration().map(IntegrationView::of)
                    .orElse(IntegrationView.NOT_CONFIGURED);
            List<WhatsAppController.TemplateResponse> templates = whatsApp.templates().stream()
                    .map(WhatsAppController.TemplateResponse::of).toList();
            List<FailureView> failures = whatsApp.recentFailures(since, PageRequest.of(0, 20)).stream()
                    .map(FailureView::of).toList();
            return new AdminDetail(tenant, integration, templates, failures, properties.webhookConfigured());
        });
    }

    @PutMapping("/{tenantId}")
    @Operation(summary = "Grava as credenciais (token criptografado) e valida na Meta")
    public AdminDetail configure(@PathVariable UUID tenantId, @Valid @RequestBody ConfigureRequest req) {
        requireTenant(tenantId);
        connector.configure(tenantId, req.phoneNumberId().trim(), req.businessAccountId().trim(), req.accessToken());
        return get(tenantId);
    }

    @PostMapping("/{tenantId}/validate")
    @Operation(summary = "Valida novamente as credenciais e os modelos na Meta")
    public AdminDetail validate(@PathVariable UUID tenantId) {
        requireTenant(tenantId);
        connector.validate(tenantId);
        return get(tenantId);
    }

    @DeleteMapping("/{tenantId}")
    @Operation(summary = "Desconecta e apaga as credenciais")
    public AdminDetail disconnect(@PathVariable UUID tenantId) {
        requireTenant(tenantId);
        connector.disconnect(tenantId);
        return get(tenantId);
    }

    private void requireTenant(UUID tenantId) {
        tenants.find(tenantId).orElseThrow(() -> ApiException.notFound("Barbearia"));
    }

    public record TenantRow(UUID id, String tradeName, String slug, boolean active, String whatsappStatus,
                            String displayPhoneNumber, long recentFailures) {}

    public record IntegrationView(String status, String phoneNumberId, String businessAccountId,
                                  boolean tokenConfigured, Instant tokenUpdatedAt, String displayPhoneNumber,
                                  String verifiedName, Instant connectedAt, Instant lastValidatedAt,
                                  String lastError, String onboardingMethod) {
        static final IntegrationView NOT_CONFIGURED = new IntegrationView("NOT_CONFIGURED", null, null, false, null,
                null, null, null, null, null, null);

        static IntegrationView of(WhatsAppIntegration i) {
            return new IntegrationView(i.getStatus().name(), i.getPhoneNumberId(), i.getBusinessAccountId(),
                    i.hasCredentials(), i.getTokenUpdatedAt(), i.getDisplayPhoneNumber(), i.getVerifiedName(),
                    i.getConnectedAt(), i.getLastValidatedAt(), i.getLastError(), i.getOnboardingMethod().name());
        }
    }

    public record FailureView(UUID id, TemplatePurpose purpose, String templateName, String status,
                              Integer errorCode, String errorTitle, int attempts, Instant createdAt) {
        static FailureView of(WhatsAppMessage m) {
            return new FailureView(m.getId(), m.getPurpose(), m.getTemplateName(), m.getStatus().name(),
                    m.getErrorCode(), m.getErrorTitle(), m.getAttempts(), m.getCreatedAt());
        }
    }

    public record AdminDetail(TenantSummary tenant, IntegrationView integration,
                              List<WhatsAppController.TemplateResponse> templates, List<FailureView> failures,
                              boolean webhookConfigured) {}

    public record ConfigureRequest(
            @NotBlank(message = "Informe o Phone Number ID.")
            @Pattern(regexp = "\\s*[0-9]{5,32}\\s*", message = "O Phone Number ID tem apenas números.")
            String phoneNumberId,
            @NotBlank(message = "Informe o WhatsApp Business Account ID.")
            @Pattern(regexp = "\\s*[0-9]{5,32}\\s*", message = "O WhatsApp Business Account ID tem apenas números.")
            String businessAccountId,
            @Pattern(regexp = "\\s*([\\x21-\\x7E]{20,2048})?\\s*", message = "Access token inválido.")
            String accessToken) {
        @Override
        public String toString() {
            return "ConfigureRequest[" + phoneNumberId + "]"; // nunca o token
        }
    }
}
