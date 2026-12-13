package br.com.barberflow.platform;

import br.com.barberflow.audit.AuditService;
import br.com.barberflow.auth.PasswordResetService;
import br.com.barberflow.auth.RegistrationService;
import br.com.barberflow.auth.RegistrationService.PlatformRegistration;
import br.com.barberflow.platform.PlanUsageService.PlanUsage;
import br.com.barberflow.platform.PlatformMetrics.Usage;
import br.com.barberflow.shared.error.ApiException;
import br.com.barberflow.shared.security.CurrentUser;
import br.com.barberflow.shared.tenancy.TenantTransactions;
import br.com.barberflow.subscription.PlanCatalog;
import br.com.barberflow.subscription.PlanCatalog.SubscriptionView;
import br.com.barberflow.subscription.SubscriptionStatus;
import br.com.barberflow.tenant.Tenant;
import br.com.barberflow.tenant.TenantAdministration;
import br.com.barberflow.tenant.TenantProfile;
import br.com.barberflow.tenant.TenantStatus;
import br.com.barberflow.user.TenantRole;
import br.com.barberflow.user.TenantUser;
import br.com.barberflow.user.TenantUserRepository;
import br.com.barberflow.whatsapp.WhatsAppDirectory;
import br.com.barberflow.whatsapp.WhatsAppDirectory.IntegrationSummary;
import br.com.barberflow.whatsapp.WhatsAppDirectory.PlatformTotals;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;

/**
 * Painel da plataforma (SUPER_ADMIN): indicadores gerais, barbearias, assinaturas e acessos.
 * Cada ação administrativa fica na auditoria da barbearia afetada, com o administrador como ator.
 */
@Service
public class PlatformAdminService {

    static final Duration RECENT = Duration.ofDays(30);
    static final Duration FAILURE_WINDOW = Duration.ofDays(7);

    public record TenantRow(Tenant tenant, SubscriptionView subscription, Usage usage,
                            IntegrationSummary whatsapp, long whatsappFailures) {}

    public record TenantDetail(TenantRow row, List<TenantUser> owners, PlanUsage planUsage) {}

    public record Overview(TenantAdministration.Counts tenants, Map<SubscriptionStatus, Long> subscriptions,
                           List<PlanCatalog.PlanUsage> plans, PlatformMetrics.Totals totals, PlatformTotals whatsapp,
                           List<TenantRow> latest) {}

    private final TenantAdministration tenants;
    private final PlanCatalog plans;
    private final PlatformMetrics metrics;
    private final WhatsAppDirectory whatsApp;
    private final RegistrationService registration;
    private final PasswordResetService passwords;
    private final PlanUsageService planUsage;
    private final TenantUserRepository memberships;
    private final TenantTransactions tx;
    private final AuditService audit;
    private final Clock clock;

    public PlatformAdminService(TenantAdministration tenants, PlanCatalog plans, PlatformMetrics metrics,
                                WhatsAppDirectory whatsApp, RegistrationService registration,
                                PasswordResetService passwords, PlanUsageService planUsage,
                                TenantUserRepository memberships, TenantTransactions tx, AuditService audit,
                                Clock clock) {
        this.audit = audit;
        this.tenants = tenants;
        this.plans = plans;
        this.metrics = metrics;
        this.whatsApp = whatsApp;
        this.registration = registration;
        this.passwords = passwords;
        this.planUsage = planUsage;
        this.memberships = memberships;
        this.tx = tx;
        this.clock = clock;
    }

    public Overview overview() {
        Instant now = clock.instant();
        Instant recent = now.minus(RECENT);
        List<TenantRow> latest = rows(tenants.search("", null,
                PageRequest.of(0, 5, Sort.by("createdAt").descending())).getContent());
        return new Overview(tenants.counts(recent), plans.countByStatus(), plans.plans(), metrics.totals(recent),
                whatsApp.totals(now.minus(FAILURE_WINDOW)), latest);
    }

    public Page<TenantRow> search(String query, TenantStatus status, Pageable pageable) {
        Page<Tenant> page = tenants.search(query, status, pageable);
        Map<UUID, TenantRow> rows = new java.util.HashMap<>();
        rows(page.getContent()).forEach(r -> rows.put(r.tenant().getId(), r));
        return page.map(t -> rows.get(t.getId()));
    }

    public TenantDetail detail(UUID tenantId) {
        Tenant tenant = tenants.require(tenantId);
        TenantRow row = rows(List.of(tenant)).getFirst();
        record Scoped(List<TenantUser> owners, PlanUsage usage) {}
        Scoped scoped = tx.inTenant(tenantId, () -> new Scoped(
                memberships.findAllWithUser().stream().filter(m -> m.getRole() == TenantRole.OWNER).toList(),
                planUsage.current()));
        return new TenantDetail(row, scoped.owners(), scoped.usage());
    }

    public List<TenantUser> users(UUID tenantId) {
        tenants.require(tenantId);
        return tx.inTenant(tenantId, memberships::findAllWithUser);
    }

    public TenantDetail create(PlatformRegistration cmd) {
        RegistrationService.Created created = registration.registerByPlatform(cmd, admin());
        passwords.sendWelcome(created.ownerUserId(), cmd.barbershopName());
        return detail(created.tenantId());
    }

    /** Reenvia ao proprietário o link para definir a senha (primeiro acesso ou senha esquecida). */
    public void sendOwnerAccess(UUID tenantId) {
        TenantDetail detail = detail(tenantId);
        TenantUser owner = detail.owners().stream().findFirst()
                .orElseThrow(() -> ApiException.unprocessable("OWNER_NOT_FOUND", "A barbearia não tem proprietário."));
        passwords.sendWelcome(owner.getUser().getId(), detail.row().tenant().getTradeName());
        UUID adminId = admin();
        tx.inTenant(tenantId, () -> {
            audit.recordFor(tenantId, adminId, "OWNER_ACCESS_SENT", "user", owner.getUser().getId(), null);
            return null;
        });
    }

    public TenantDetail updateProfile(UUID tenantId, TenantProfile profile) {
        tenants.updateProfile(tenantId, profile, admin());
        return detail(tenantId);
    }

    public TenantDetail changeStatus(UUID tenantId, TenantStatus status, String reason) {
        tenants.changeStatus(tenantId, status, reason, admin());
        return detail(tenantId);
    }

    public TenantDetail changeSubscription(UUID tenantId, PlanCatalog.SubscriptionChange change) {
        tenants.require(tenantId);
        plans.changeSubscription(tenantId, change);
        return detail(tenantId);
    }

    // ------------------------------------------------------------------ internos

    private List<TenantRow> rows(List<Tenant> page) {
        if (page.isEmpty()) {
            return List.of();
        }
        Instant now = clock.instant();
        List<UUID> ids = page.stream().map(Tenant::getId).toList();
        Map<UUID, SubscriptionView> subs = plans.subscriptions(ids);
        Map<UUID, Usage> usage = metrics.usage(ids, now.minus(RECENT));
        Map<UUID, IntegrationSummary> integrations = whatsApp.summaries(ids);
        Map<UUID, Long> failures = whatsApp.failureCounts(ids, now.minus(FAILURE_WINDOW));
        return page.stream().map(t -> new TenantRow(t, subs.get(t.getId()),
                usage.getOrDefault(t.getId(), Usage.EMPTY), integrations.get(t.getId()),
                failures.getOrDefault(t.getId(), 0L))).toList();
    }

    private static UUID admin() {
        return CurrentUser.require().userId();
    }
}
