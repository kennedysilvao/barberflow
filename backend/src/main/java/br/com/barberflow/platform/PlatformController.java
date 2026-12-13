package br.com.barberflow.platform;

import br.com.barberflow.auth.RegistrationService.PlatformRegistration;
import br.com.barberflow.platform.PlanUsageService.PlanUsage;
import br.com.barberflow.platform.PlatformAdminService.Overview;
import br.com.barberflow.platform.PlatformAdminService.TenantDetail;
import br.com.barberflow.platform.PlatformAdminService.TenantRow;
import br.com.barberflow.shared.validation.Normalize;
import br.com.barberflow.subscription.PlanCatalog;
import br.com.barberflow.subscription.PlanCatalog.SubscriptionView;
import br.com.barberflow.subscription.SubscriptionPlan;
import br.com.barberflow.subscription.SubscriptionStatus;
import br.com.barberflow.tenant.TenantController.UpdateTenantRequest;
import br.com.barberflow.tenant.TenantStatus;
import br.com.barberflow.user.TenantUser;
import br.com.barberflow.whatsapp.IntegrationStatus;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Painel da plataforma: somente SUPER_ADMIN. */
@RestController
@RequestMapping("/api/admin")
@Tag(name = "Plataforma")
@PreAuthorize("hasRole('SUPER_ADMIN')")
public class PlatformController {

    private final PlatformAdminService service;

    public PlatformController(PlatformAdminService service) {
        this.service = service;
    }

    @GetMapping("/overview")
    @Operation(summary = "Indicadores gerais da plataforma")
    public OverviewResponse overview() {
        return OverviewResponse.of(service.overview());
    }

    @GetMapping("/tenants")
    @Operation(summary = "Barbearias com plano, uso e situação do WhatsApp (busca por nome, endereço ou e-mail)")
    public PageResponse<TenantRowResponse> tenants(@RequestParam(required = false) String q,
                                                   @RequestParam(required = false) TenantStatus status,
                                                   @RequestParam(defaultValue = "0") int page,
                                                   @RequestParam(defaultValue = "20") int size) {
        Page<TenantRow> result = service.search(q, status, PageRequest.of(Math.max(page, 0),
                Math.min(Math.max(size, 1), 100), Sort.by("tradeName").ascending()));
        return new PageResponse<>(result.getContent().stream().map(TenantRowResponse::of).toList(),
                result.getNumber(), result.getSize(), result.getTotalElements(), result.getTotalPages());
    }

    @PostMapping("/tenants")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Cadastra barbearia e proprietário; o proprietário recebe o link para definir a senha")
    public TenantDetailResponse create(@Valid @RequestBody CreateTenantRequest req) {
        return TenantDetailResponse.of(service.create(new PlatformRegistration(req.barbershopName(), req.slug(),
                req.phone(), req.ownerName(), req.email(), req.planId(), req.subscriptionStatus())));
    }

    @GetMapping("/tenants/{id}")
    @Operation(summary = "Detalhe da barbearia: dados, proprietário, assinatura, limites e uso")
    public TenantDetailResponse detail(@PathVariable UUID id) {
        return TenantDetailResponse.of(service.detail(id));
    }

    @PutMapping("/tenants/{id}")
    @Operation(summary = "Edita os dados cadastrais da barbearia")
    public TenantDetailResponse update(@PathVariable UUID id, @Valid @RequestBody UpdateTenantRequest req) {
        return TenantDetailResponse.of(service.updateProfile(id, req.toProfile()));
    }

    @PostMapping("/tenants/{id}/block")
    @Operation(summary = "Bloqueia a barbearia: encerra o acesso da equipe e tira do ar a página pública")
    public TenantDetailResponse block(@PathVariable UUID id, @Valid @RequestBody BlockRequest req) {
        return TenantDetailResponse.of(service.changeStatus(id, TenantStatus.BLOCKED, Normalize.text(req.reason())));
    }

    @PostMapping("/tenants/{id}/activate")
    @Operation(summary = "Reativa a barbearia")
    public TenantDetailResponse activate(@PathVariable UUID id) {
        return TenantDetailResponse.of(service.changeStatus(id, TenantStatus.ACTIVE, null));
    }

    @PutMapping("/tenants/{id}/subscription")
    @Operation(summary = "Altera plano e situação da assinatura (controle manual, sem cobrança)")
    public TenantDetailResponse subscription(@PathVariable UUID id, @Valid @RequestBody SubscriptionRequest req) {
        return TenantDetailResponse.of(service.changeSubscription(id, new PlanCatalog.SubscriptionChange(
                req.planId(), req.status(), req.trialEndsAt(), req.currentPeriodEnd(), Normalize.text(req.notes()))));
    }

    @GetMapping("/tenants/{id}/users")
    @Operation(summary = "Acessos da equipe da barbearia")
    public List<UserResponse> users(@PathVariable UUID id) {
        return service.users(id).stream().map(UserResponse::of).toList();
    }

    @PostMapping("/tenants/{id}/owner-access")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Envia ao proprietário o link para definir a senha")
    public void ownerAccess(@PathVariable UUID id) {
        service.sendOwnerAccess(id);
    }

    // ------------------------------------------------------------------ DTOs

    public record CreateTenantRequest(
            @NotBlank(message = "Informe o nome da barbearia.") @Size(max = 120) String barbershopName,
            @NotBlank(message = "Informe o endereço da página.") @Size(max = 50) String slug,
            @Size(max = 20) String phone,
            @NotBlank(message = "Informe o nome do proprietário.") @Size(max = 120) String ownerName,
            @NotBlank(message = "Informe o e-mail.") @Email(message = "E-mail inválido.") @Size(max = 254) String email,
            UUID planId,
            @NotNull(message = "Informe a situação da assinatura.") SubscriptionStatus subscriptionStatus) {}

    public record BlockRequest(
            @NotBlank(message = "Informe o motivo do bloqueio.") @Size(max = 300, message = "Use no máximo 300 caracteres.")
            String reason) {}

    public record SubscriptionRequest(
            @NotNull(message = "Escolha o plano.") UUID planId,
            @NotNull(message = "Informe a situação.") SubscriptionStatus status,
            LocalDate trialEndsAt,
            LocalDate currentPeriodEnd,
            @Size(max = 500, message = "Use no máximo 500 caracteres.") String notes) {}

    public record PageResponse<T>(List<T> items, int page, int size, long totalItems, int totalPages) {}

    public record PlanSummary(UUID id, String code, String name, Integer maxBarbers, Integer maxStaffUsers,
                              boolean whatsappEnabled) {
        static PlanSummary of(SubscriptionPlan p) {
            return p == null ? null : new PlanSummary(p.getId(), p.getCode(), p.getName(), p.getMaxBarbers(),
                    p.getMaxStaffUsers(), p.isWhatsappEnabled());
        }
    }

    public record SubscriptionResponse(PlanSummary plan, SubscriptionStatus status, Instant startedAt,
                                       LocalDate trialEndsAt, LocalDate currentPeriodEnd, String notes) {
        static SubscriptionResponse of(SubscriptionView v) {
            return v == null ? null : new SubscriptionResponse(PlanSummary.of(v.plan()), v.subscription().getStatus(),
                    v.subscription().getStartedAt(), v.subscription().getTrialEndsAt(),
                    v.subscription().getCurrentPeriodEnd(), v.subscription().getNotes());
        }
    }

    public record UsageResponse(long activeUsers, long activeBarbers, long appointments, long appointmentsLast30Days) {}

    public record WhatsAppResponse(IntegrationStatus status, String displayPhoneNumber, long failuresLast7Days) {}

    public record TenantRowResponse(UUID id, String tradeName, String slug, String email, TenantStatus status,
                                    Instant createdAt, SubscriptionResponse subscription, UsageResponse usage,
                                    WhatsAppResponse whatsapp) {
        static TenantRowResponse of(TenantRow r) {
            var t = r.tenant();
            var u = r.usage();
            return new TenantRowResponse(t.getId(), t.getTradeName(), t.getSlug(), t.getEmail(), t.getStatus(),
                    t.getCreatedAt(), SubscriptionResponse.of(r.subscription()),
                    new UsageResponse(u.activeUsers(), u.activeBarbers(), u.appointments(), u.appointmentsRecent()),
                    new WhatsAppResponse(r.whatsapp() == null ? null : r.whatsapp().status(),
                            r.whatsapp() == null ? null : r.whatsapp().displayPhoneNumber(), r.whatsappFailures()));
        }
    }

    public record OwnerResponse(UUID userId, String fullName, String email, Instant lastLoginAt) {}

    public record LimitsResponse(Integer maxBarbers, long activeBarbers, Integer maxStaffUsers, long staffUsers,
                                 boolean whatsappEnabled) {
        static LimitsResponse of(PlanUsage u) {
            var plan = u.current().map(c -> c.plan()).orElse(null);
            return new LimitsResponse(plan == null ? null : plan.getMaxBarbers(), u.activeBarbers(),
                    plan == null ? null : plan.getMaxStaffUsers(), u.staffUsers(),
                    plan == null || plan.isWhatsappEnabled());
        }
    }

    public record TenantDetailResponse(TenantRowResponse summary,
                                       br.com.barberflow.tenant.TenantController.TenantResponse profile,
                                       String statusReason, Instant statusChangedAt, List<OwnerResponse> owners,
                                       LimitsResponse limits) {
        static TenantDetailResponse of(TenantDetail d) {
            var t = d.row().tenant();
            return new TenantDetailResponse(TenantRowResponse.of(d.row()),
                    br.com.barberflow.tenant.TenantController.TenantResponse.of(t),
                    t.getStatusReason(), t.getStatusChangedAt(),
                    d.owners().stream().map(o -> new OwnerResponse(o.getUser().getId(), o.getUser().getFullName(),
                            o.getUser().getEmail(), o.getUser().getLastLoginAt())).toList(),
                    LimitsResponse.of(d.planUsage()));
        }
    }

    public record UserResponse(UUID membershipId, String fullName, String email, String role, String status,
                               Instant lastLoginAt, Instant createdAt) {
        static UserResponse of(TenantUser m) {
            return new UserResponse(m.getId(), m.getUser().getFullName(), m.getUser().getEmail(), m.getRole().name(),
                    m.getStatus().name(), m.getUser().getLastLoginAt(), m.getCreatedAt());
        }
    }

    public record OverviewResponse(Map<TenantStatus, Long> tenantsByStatus, long tenantsLast30Days,
                                   Map<SubscriptionStatus, Long> subscriptionsByStatus, List<PlanCount> plans,
                                   long activeUsers, long activeBarbers, long appointmentsLast30Days,
                                   Map<IntegrationStatus, Long> whatsappByStatus, long whatsappFailuresLast7Days,
                                   List<TenantRowResponse> latestTenants) {
        static OverviewResponse of(Overview o) {
            return new OverviewResponse(o.tenants().byStatus(), o.tenants().createdSince(), o.subscriptions(),
                    o.plans().stream().map(p -> new PlanCount(p.plan().getId(), p.plan().getName(), p.tenants())).toList(),
                    o.totals().activeUsers(), o.totals().activeBarbers(), o.totals().appointmentsRecent(),
                    o.whatsapp().integrations(), o.whatsapp().failures(),
                    o.latest().stream().map(TenantRowResponse::of).toList());
        }
    }

    public record PlanCount(UUID planId, String name, long tenants) {}
}
