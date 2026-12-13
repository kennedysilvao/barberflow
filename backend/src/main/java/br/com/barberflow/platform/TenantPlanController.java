package br.com.barberflow.platform;

import br.com.barberflow.platform.PlatformController.LimitsResponse;
import br.com.barberflow.platform.PlatformController.PlanSummary;
import br.com.barberflow.subscription.SubscriptionStatus;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.LocalDate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** Plano contratado e uso dos limites, visto pelo proprietário. */
@RestController
@Tag(name = "Barbearia")
@PreAuthorize("hasAuthority('TENANT_SETTINGS_MANAGE')")
public class TenantPlanController {

    private final PlanUsageService usage;

    public TenantPlanController(PlanUsageService usage) {
        this.usage = usage;
    }

    @GetMapping("/api/plan")
    @Operation(summary = "Plano da barbearia, situação da assinatura e uso dos limites")
    public CurrentPlanResponse current() {
        var u = usage.current();
        var current = u.current().orElse(null);
        return new CurrentPlanResponse(current == null ? null : PlanSummary.of(current.plan()),
                current == null ? null : current.subscription().getStatus(),
                current == null ? null : current.subscription().getTrialEndsAt(),
                current == null ? null : current.subscription().getCurrentPeriodEnd(),
                LimitsResponse.of(u));
    }

    public record CurrentPlanResponse(PlanSummary plan, SubscriptionStatus status, LocalDate trialEndsAt,
                                      LocalDate currentPeriodEnd, LimitsResponse limits) {}
}
