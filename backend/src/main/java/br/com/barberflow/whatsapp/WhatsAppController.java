package br.com.barberflow.whatsapp;

import br.com.barberflow.shared.tenancy.TenantContext;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * WhatsApp da barbearia (proprietário): situação da conexão e modelos de mensagem.
 * As credenciais são configuradas pela equipe da plataforma e nunca aparecem aqui.
 */
@RestController
@RequestMapping("/api/whatsapp")
@Tag(name = "WhatsApp")
@PreAuthorize("hasAuthority('WHATSAPP_MANAGE')")
public class WhatsAppController {

    private final WhatsAppService whatsApp;
    private final WhatsAppConnector connector;
    private final WhatsAppProperties properties;

    public WhatsAppController(WhatsAppService whatsApp, WhatsAppConnector connector, WhatsAppProperties properties) {
        this.whatsApp = whatsApp;
        this.connector = connector;
        this.properties = properties;
    }

    @GetMapping
    @Operation(summary = "Situação da integração (sem credenciais)")
    public StatusResponse status() {
        return whatsApp.integration().map(i -> new StatusResponse(i.getStatus().name(), i.getDisplayPhoneNumber(),
                        i.getVerifiedName(), i.getConnectedAt(), i.getLastValidatedAt(), i.getLastError(),
                        properties.webhookConfigured()))
                .orElse(new StatusResponse("NOT_CONFIGURED", null, null, null, null, null,
                        properties.webhookConfigured()));
    }

    @GetMapping("/templates")
    @Operation(summary = "Modelos de mensagem usados em cada notificação")
    public List<TemplateResponse> templates() {
        return whatsApp.templates().stream().map(TemplateResponse::of).toList();
    }

    @PutMapping("/templates")
    @Operation(summary = "Define nome e idioma dos modelos aprovados na Meta")
    public List<TemplateResponse> updateTemplates(@Valid @RequestBody TemplatesRequest req) {
        Map<TemplatePurpose, WhatsAppService.TemplateInput> input = new EnumMap<>(TemplatePurpose.class);
        req.templates().forEach(t -> input.put(t.purpose(),
                new WhatsAppService.TemplateInput(t.name().trim(), t.language().trim())));
        return whatsApp.updateTemplates(input).stream().map(TemplateResponse::of).toList();
    }

    @PostMapping("/templates/check")
    @Operation(summary = "Consulta na Meta o status dos modelos configurados")
    public List<TemplateResponse> checkTemplates() {
        connector.checkTemplates(TenantContext.requireTenantId());
        return templates();
    }

    public record StatusResponse(String status, String displayPhoneNumber, String verifiedName, Instant connectedAt,
                                 Instant lastValidatedAt, String lastError, boolean webhookConfigured) {}

    public record TemplateResponse(TemplatePurpose purpose, String name, String language, String metaStatus,
                                   Instant checkedAt) {
        static TemplateResponse of(WhatsAppService.TemplateView v) {
            return new TemplateResponse(v.purpose(), v.name(), v.language(), v.metaStatus(), v.checkedAt());
        }
    }

    public record TemplateItem(
            @NotNull(message = "Informe a finalidade.") TemplatePurpose purpose,
            @NotBlank(message = "Informe o nome do modelo.") @Size(max = 512)
            @Pattern(regexp = "\\s*[a-z0-9_]+\\s*", message = "Use apenas letras minúsculas, números e _ (como na Meta).")
            String name,
            @NotBlank(message = "Informe o idioma.")
            @Pattern(regexp = "\\s*[a-z]{2,3}(_[A-Z]{2})?\\s*", message = "Idioma inválido (ex.: pt_BR).")
            String language) {}

    public record TemplatesRequest(@NotNull @Size(min = 4, max = 4, message = "Informe os quatro modelos.")
                                   List<@Valid TemplateItem> templates) {}
}
