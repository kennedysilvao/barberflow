package br.com.barberflow.subscription;

import br.com.barberflow.audit.AuditService;
import br.com.barberflow.shared.error.ApiException;
import br.com.barberflow.shared.security.CurrentUser;
import br.com.barberflow.shared.tenancy.SystemAccess;
import br.com.barberflow.shared.tenancy.TenantTransactions;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Catálogo de planos e assinaturas de todas as barbearias, para a administração da
 * plataforma e para o cadastro de novas barbearias.
 */
@Component
@SystemAccess("Planos são globais e a plataforma gerencia a assinatura de qualquer barbearia.")
public class PlanCatalog {

    public record PlanUsage(SubscriptionPlan plan, long tenants) {}

    public record SubscriptionView(TenantSubscription subscription, SubscriptionPlan plan) {}

    public record SubscriptionChange(UUID planId, SubscriptionStatus status, LocalDate trialEndsAt,
                                     LocalDate currentPeriodEnd, String notes) {}

    private final SubscriptionPlanRepository plans;
    private final TenantSubscriptionRepository subscriptions;
    private final TenantTransactions tx;
    private final AuditService audit;
    private final Clock clock;

    public PlanCatalog(SubscriptionPlanRepository plans, TenantSubscriptionRepository subscriptions,
                       TenantTransactions tx, AuditService audit, Clock clock) {
        this.plans = plans;
        this.subscriptions = subscriptions;
        this.tx = tx;
        this.audit = audit;
        this.clock = clock;
    }

    // ---------------------------------------------------------------- planos

    public List<PlanUsage> plans() {
        return tx.inSystem(() -> {
            Map<UUID, Long> counts = new HashMap<>();
            subscriptions.countByPlan().forEach(r -> counts.put((UUID) r[0], ((Number) r[1]).longValue()));
            return plans.findAllByOrderByActiveDescNameAsc().stream()
                    .map(p -> new PlanUsage(p, counts.getOrDefault(p.getId(), 0L))).toList();
        });
    }

    public SubscriptionPlan create(String code, PlanTerms terms) {
        return tx.inSystem(() -> {
            if (plans.existsByCode(code)) {
                throw ApiException.conflict("PLAN_CODE_TAKEN", "Já existe um plano com este código.");
            }
            SubscriptionPlan plan = plans.save(new SubscriptionPlan(code, terms));
            audit.recordFor(null, actor(), "PLAN_CREATED", "subscription_plan", plan.getId(), Map.of("code", code));
            return plan;
        });
    }

    public SubscriptionPlan update(UUID id, PlanTerms terms, boolean active) {
        return tx.inSystem(() -> {
            SubscriptionPlan plan = require(id);
            if (!active && plan.isDefaultPlan()) {
                throw ApiException.unprocessable("DEFAULT_PLAN_REQUIRED",
                        "O plano padrão não pode ser desativado. Defina outro plano como padrão antes.");
            }
            plan.update(terms);
            plan.changeActive(active);
            audit.recordFor(null, actor(), "PLAN_UPDATED", "subscription_plan", id, planDetails(plan));
            return plan;
        });
    }

    /** Plano atribuído às novas barbearias. */
    public SubscriptionPlan makeDefault(UUID id) {
        return tx.inSystem(() -> {
            SubscriptionPlan plan = require(id);
            if (!plan.isActive()) {
                throw ApiException.unprocessable("PLAN_INACTIVE", "Ative o plano antes de torná-lo padrão.");
            }
            plans.findByDefaultPlanTrue().filter(p -> !p.getId().equals(id)).ifPresent(previous -> {
                previous.markDefault(false);
                plans.flush();
            });
            plan.markDefault(true);
            audit.recordFor(null, actor(), "PLAN_DEFAULT_CHANGED", "subscription_plan", id, Map.of("code", plan.getCode()));
            return plan;
        });
    }

    // ---------------------------------------------------------------- assinaturas

    /**
     * Cria a assinatura de uma barbearia recém-cadastrada, dentro da transação de sistema
     * que cria o tenant. Sem plano informado, usa o plano padrão.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public TenantSubscription start(UUID tenantId, UUID planId, SubscriptionStatus status) {
        SubscriptionPlan plan = planId == null
                ? plans.findByDefaultPlanTrue().orElseThrow(() -> new IllegalStateException("Nenhum plano padrão"))
                : plans.findById(planId).filter(SubscriptionPlan::isActive)
                        .orElseThrow(() -> ApiException.unprocessable("PLAN_INACTIVE", "Escolha um plano ativo."));
        return subscriptions.save(new TenantSubscription(tenantId, plan.getId(), status, clock.instant()));
    }

    public Map<UUID, SubscriptionView> subscriptions(Collection<UUID> tenantIds) {
        if (tenantIds.isEmpty()) {
            return Map.of();
        }
        return tx.inSystem(() -> {
            Map<UUID, SubscriptionPlan> byId = plans.findAll().stream()
                    .collect(Collectors.toMap(SubscriptionPlan::getId, Function.identity()));
            Map<UUID, SubscriptionView> result = new LinkedHashMap<>();
            subscriptions.findAllByTenantIdIn(tenantIds).forEach(s ->
                    result.put(s.getTenantId(), new SubscriptionView(s, byId.get(s.getPlanId()))));
            return result;
        });
    }

    public SubscriptionView changeSubscription(UUID tenantId, SubscriptionChange change) {
        return tx.inSystem(() -> {
            SubscriptionPlan plan = require(change.planId());
            TenantSubscription sub = subscriptions.findByTenantId(tenantId)
                    .orElseThrow(() -> ApiException.notFound("Assinatura"));
            if (!plan.isActive() && !plan.getId().equals(sub.getPlanId())) {
                throw ApiException.unprocessable("PLAN_INACTIVE", "Escolha um plano ativo.");
            }
            if (change.trialEndsAt() != null && change.currentPeriodEnd() != null
                    && change.currentPeriodEnd().isBefore(change.trialEndsAt())) {
                throw ApiException.unprocessable("INVALID_SUBSCRIPTION_DATES",
                        "O fim do período pago não pode ser anterior ao fim do teste.");
            }
            UUID previousPlan = sub.getPlanId();
            SubscriptionStatus previousStatus = sub.getStatus();
            sub.change(plan.getId(), change.status(), change.trialEndsAt(), change.currentPeriodEnd(), change.notes());
            Map<String, Object> details = new LinkedHashMap<>();
            details.put("plan", plan.getCode());
            details.put("status", change.status().name());
            details.put("previousPlanId", previousPlan.toString());
            details.put("previousStatus", previousStatus.name());
            audit.recordFor(tenantId, actor(), "SUBSCRIPTION_CHANGED", "tenant_subscription", sub.getId(), details);
            return new SubscriptionView(sub, plan);
        });
    }

    /** Distribuição para os indicadores da plataforma. */
    public Map<SubscriptionStatus, Long> countByStatus() {
        return tx.inSystem(() -> {
            Map<SubscriptionStatus, Long> counts = new LinkedHashMap<>();
            subscriptions.countByStatus().forEach(r ->
                    counts.put((SubscriptionStatus) r[0], ((Number) r[1]).longValue()));
            return counts;
        });
    }

    private SubscriptionPlan require(UUID id) {
        return plans.findById(id).orElseThrow(() -> ApiException.notFound("Plano"));
    }

    private static UUID actor() {
        return CurrentUser.find().map(u -> u.userId()).orElse(null);
    }

    private static Map<String, Object> planDetails(SubscriptionPlan p) {
        Map<String, Object> d = new LinkedHashMap<>();
        d.put("code", p.getCode());
        d.put("maxBarbers", p.getMaxBarbers());
        d.put("maxStaffUsers", p.getMaxStaffUsers());
        d.put("whatsappEnabled", p.isWhatsappEnabled());
        d.put("active", p.isActive());
        return d;
    }
}
