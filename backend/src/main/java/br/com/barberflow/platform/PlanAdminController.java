package br.com.barberflow.platform;

import br.com.barberflow.shared.error.ApiException;
import br.com.barberflow.shared.validation.Normalize;
import br.com.barberflow.subscription.PlanCatalog;
import br.com.barberflow.subscription.PlanTerms;
import br.com.barberflow.subscription.SubscriptionPlan;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Catálogo de planos e limites: somente SUPER_ADMIN. */
@RestController
@RequestMapping("/api/admin/plans")
@Tag(name = "Plataforma")
@PreAuthorize("hasRole('SUPER_ADMIN')")
public class PlanAdminController {

    private final PlanCatalog catalog;

    public PlanAdminController(PlanCatalog catalog) {
        this.catalog = catalog;
    }

    @GetMapping
    @Operation(summary = "Planos com a quantidade de barbearias em cada um")
    public List<PlanResponse> list() {
        return catalog.plans().stream().map(u -> PlanResponse.of(u.plan(), u.tenants())).toList();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Cria um plano")
    public PlanResponse create(@Valid @RequestBody CreatePlanRequest req) {
        return PlanResponse.of(catalog.create(req.code(), req.terms().toTerms()), 0);
    }

    @PutMapping("/{id}")
    @Operation(summary = "Edita nome, preço informativo, limites e ativação do plano")
    public PlanResponse update(@PathVariable UUID id, @Valid @RequestBody UpdatePlanRequest req) {
        catalog.update(id, req.terms().toTerms(), req.active());
        return find(id);
    }

    @PostMapping("/{id}/default")
    @Operation(summary = "Define o plano atribuído às novas barbearias")
    public PlanResponse makeDefault(@PathVariable UUID id) {
        catalog.makeDefault(id);
        return find(id);
    }

    private PlanResponse find(UUID id) {
        return catalog.plans().stream().filter(u -> u.plan().getId().equals(id)).findFirst()
                .map(u -> PlanResponse.of(u.plan(), u.tenants()))
                .orElseThrow(() -> ApiException.notFound("Plano"));
    }

    public record Terms(
            @NotBlank(message = "Informe o nome.") @Size(max = 80, message = "Use no máximo 80 caracteres.") String name,
            @Size(max = 500, message = "Use no máximo 500 caracteres.") String description,
            @Min(value = 0, message = "Preço inválido.") @Max(value = 100_000_000, message = "Preço inválido.") Integer priceCents,
            @Min(value = 1, message = "Use de 1 a 1000, ou deixe sem limite.") @Max(value = 1000, message = "Use de 1 a 1000, ou deixe sem limite.") Integer maxBarbers,
            @Min(value = 1, message = "Use de 1 a 1000, ou deixe sem limite.") @Max(value = 1000, message = "Use de 1 a 1000, ou deixe sem limite.") Integer maxStaffUsers,
            @NotNull Boolean whatsappEnabled) {

        PlanTerms toTerms() {
            return new PlanTerms(Normalize.text(name), Normalize.text(description), priceCents, maxBarbers,
                    maxStaffUsers, whatsappEnabled);
        }
    }

    public record CreatePlanRequest(
            @NotBlank(message = "Informe o código.")
            @Pattern(regexp = "^[a-z0-9][a-z0-9-]{1,38}[a-z0-9]$",
                    message = "Use de 3 a 40 letras minúsculas, números ou hífens.") String code,
            @NotNull @Valid Terms terms) {}

    public record UpdatePlanRequest(@NotNull @Valid Terms terms, @NotNull Boolean active) {}

    public record PlanResponse(UUID id, String code, String name, String description, Integer priceCents,
                               Integer maxBarbers, Integer maxStaffUsers, boolean whatsappEnabled, boolean defaultPlan,
                               boolean active, long tenants) {
        static PlanResponse of(SubscriptionPlan p, long tenants) {
            return new PlanResponse(p.getId(), p.getCode(), p.getName(), p.getDescription(), p.getPriceCents(),
                    p.getMaxBarbers(), p.getMaxStaffUsers(), p.isWhatsappEnabled(), p.isDefaultPlan(), p.isActive(),
                    tenants);
        }
    }
}
