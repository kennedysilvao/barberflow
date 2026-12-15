package br.com.barberflow.platform;

import static org.assertj.core.api.Assertions.assertThat;

import br.com.barberflow.audit.AuditService;
import br.com.barberflow.auth.PasswordResetService;
import br.com.barberflow.shared.tenancy.TenantTransactions;
import br.com.barberflow.support.ApiClient;
import br.com.barberflow.support.IntegrationTest;
import br.com.barberflow.user.UserRepository;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import tools.jackson.databind.JsonNode;

class PlatformAdminIntegrationTest extends IntegrationTest {

    private static final Pattern TOKEN = Pattern.compile("token=([A-Za-z0-9_-]+)");

    @Autowired
    private UserRepository users;
    @Autowired
    private PasswordResetService passwords;
    @Autowired
    private AuditService audit;
    @Autowired
    private TenantTransactions tx;

    @Test
    void onlyPlatformAdminsReachTheAdminApi() {
        RegisteredTenant t = registerTenant();
        for (String path : List.of("/api/admin/overview", "/api/admin/tenants", "/api/admin/plans",
                "/api/admin/tenants/" + t.tenantId(), "/api/admin/tenants/" + t.tenantId() + "/users")) {
            assertThat(t.owner().get(path).status()).as(path).isEqualTo(403);
            assertThat(newClient().get(path).status()).as(path).isEqualTo(401);
        }
        assertThat(t.owner().post("/api/admin/tenants/" + t.tenantId() + "/block", Map.of("reason", "x")).status())
                .isEqualTo(403);
        assertThat(superAdmin().get("/api/admin/tenants/" + UUID.randomUUID()).status()).isEqualTo(404);
    }

    @Test
    void selfRegistrationStartsOnTheDefaultPlanAndOwnerSeesPlanWithoutInternalNotes() {
        RegisteredTenant t = registerTenant();
        JsonNode plan = t.owner().get("/api/plan").json();
        assertThat(plan.path("plan").path("code").asString()).isEqualTo(defaultPlanCode());
        assertThat(plan.path("status").asString()).isEqualTo("TRIAL");
        assertThat(plan.path("limits").path("staffUsers").asLong()).isEqualTo(1);
        assertThat(plan.toString()).doesNotContain("notes");

        ApiClient admin = superAdmin();
        UUID planId = UUID.fromString(plan.path("plan").path("id").asString());
        assertThat(admin.put("/api/admin/tenants/" + t.tenantId() + "/subscription", Map.of("planId", planId,
                "status", "ACTIVE", "currentPeriodEnd", "2027-12-31", "notes", "Pago por boleto")).status())
                .isEqualTo(200);
        JsonNode after = t.owner().get("/api/plan").json();
        assertThat(after.path("status").asString()).isEqualTo("ACTIVE");
        assertThat(after.path("currentPeriodEnd").asString()).isEqualTo("2027-12-31");
        assertThat(after.toString()).doesNotContain("boleto");
        assertThat(auditCount(t.tenantId(), "SUBSCRIPTION_CHANGED")).isEqualTo(1);
    }

    @Test
    void platformCreatesBarbershopAndOwnerDefinesThePasswordThroughTheEmailLink() {
        ApiClient admin = superAdmin();
        String slug = unique("criada");
        String email = unique("dono-criado") + "@teste.com";
        ApiClient.Response created = admin.post("/api/admin/tenants", createBody(slug, email, null, "ACTIVE"));
        assertThat(created.status()).as("%s", created.json()).isEqualTo(201);
        JsonNode summary = created.json().path("summary");
        UUID tenantId = UUID.fromString(summary.path("id").asString());
        assertThat(summary.path("slug").asString()).isEqualTo(slug);
        assertThat(summary.path("subscription").path("status").asString()).isEqualTo("ACTIVE");
        assertThat(created.json().path("owners").get(0).path("email").asString()).isEqualTo(email);
        assertThat(created.json().toString()).doesNotContain("password");

        // Sem senha conhecida até usar o link.
        assertThat(newClient().post("/api/auth/login", Map.of("email", email, "password", DEFAULT_PASSWORD)).status())
                .isEqualTo(401);
        String body = mail.lastTo(email).orElseThrow().textBody();
        assertThat(body).contains("Barbearia Criada").contains("72 horas");
        Matcher m = TOKEN.matcher(body);
        assertThat(m.find()).isTrue();
        assertThat(newClient().post("/api/auth/password/reset", Map.of("token", m.group(1), "newPassword", "SenhaNova789"))
                .status()).isEqualTo(204);
        ApiClient owner = login(email, "SenhaNova789");
        assertThat(owner.get("/api/me").json().path("tenant").path("id").asString()).isEqualTo(tenantId.toString());

        assertThat(admin.post("/api/admin/tenants", createBody(slug, unique("x") + "@teste.com", null, "TRIAL")).code())
                .isEqualTo("SLUG_TAKEN");
        assertThat(admin.post("/api/admin/tenants", createBody(unique("outra"), email, null, "TRIAL")).code())
                .isEqualTo("EMAIL_TAKEN");
        assertThat(admin.post("/api/admin/tenants", Map.of("slug", "x")).status()).isEqualTo(400);
        assertThat(auditCount(tenantId, "TENANT_CREATED_BY_PLATFORM")).isEqualTo(1);

        long before = mail.countTo(email);
        assertThat(admin.post("/api/admin/tenants/" + tenantId + "/owner-access", Map.of()).status()).isEqualTo(204);
        assertThat(mail.countTo(email)).isEqualTo(before + 1);
        assertThat(auditCount(tenantId, "OWNER_ACCESS_SENT")).isEqualTo(1);
    }

    @Test
    void blockingCutsAccessImmediatelyAndReactivationRestoresIt() {
        Shop shop = openShop();
        ApiClient admin = superAdmin();
        ApiClient visitor = newClient();
        String token = visitor.post("/api/public/barbershops/" + shop.slug() + "/appointments",
                publicBooking(shop.serviceId())).json().path("manageToken").asString();
        assertThat(token).isNotBlank();

        ApiClient.Response noReason = admin.post("/api/admin/tenants/" + shop.tenant().tenantId() + "/block",
                Map.of("reason", " "));
        assertThat(noReason.status()).isEqualTo(400);

        ApiClient.Response blocked = admin.post("/api/admin/tenants/" + shop.tenant().tenantId() + "/block",
                Map.of("reason", "Pagamento em atraso"));
        assertThat(blocked.status()).isEqualTo(200);
        assertThat(blocked.json().path("summary").path("status").asString()).isEqualTo("BLOCKED");
        assertThat(blocked.json().path("statusReason").asString()).isEqualTo("Pagamento em atraso");

        assertThat(shop.owner().get("/api/me").status()).isEqualTo(401);
        ApiClient.Response login = newClient().post("/api/auth/login",
                Map.of("email", shop.tenant().ownerEmail(), "password", DEFAULT_PASSWORD));
        assertThat(login.status()).isEqualTo(403);
        assertThat(login.code()).isEqualTo("ACCOUNT_UNAVAILABLE");
        assertThat(visitor.get("/api/public/barbershops/" + shop.slug()).status()).isEqualTo(404);
        assertThat(visitor.post("/api/public/appointments/lookup", Map.of("token", token)).status()).isEqualTo(404);
        assertThat(auditCount(shop.tenant().tenantId(), "TENANT_BLOCKED")).isEqualTo(1);

        JsonNode blockedList = admin.get("/api/admin/tenants?status=BLOCKED&q=" + shop.slug()).json();
        assertThat(blockedList.path("totalItems").asLong()).isEqualTo(1);

        ApiClient.Response active = admin.post("/api/admin/tenants/" + shop.tenant().tenantId() + "/activate", Map.of());
        assertThat(active.json().path("summary").path("status").asString()).isEqualTo("ACTIVE");
        assertThat(active.json().path("statusReason").isNull()).isTrue();
        login(shop.tenant().ownerEmail(), DEFAULT_PASSWORD);
        assertThat(visitor.get("/api/public/barbershops/" + shop.slug()).status()).isEqualTo(200);
        assertThat(visitor.post("/api/public/appointments/lookup", Map.of("token", token)).status()).isEqualTo(200);
    }

    @Test
    void planLimitsBlockNewBarbersAndAccessesButKeepExistingOnes() {
        ApiClient admin = superAdmin();
        Shop shop = openShop(); // dois barbeiros ativos, só o proprietário com acesso
        UUID planId = createPlan(admin, unique("basico"), 2, 2, false);
        assertThat(admin.put("/api/admin/tenants/" + shop.tenant().tenantId() + "/subscription",
                Map.of("planId", planId, "status", "ACTIVE")).status()).isEqualTo(200);

        ApiClient.Response third = shop.owner().post("/api/barbers", Map.of("name", "Carlos", "phone", "(11) 98888-1111"));
        assertThat(third.status()).isEqualTo(422);
        assertThat(third.code()).isEqualTo("PLAN_LIMIT_REACHED");
        assertThat(third.json().path("detail").asString()).contains("2 barbeiros");

        assertThat(shop.owner().put("/api/barbers/" + shop.barberB() + "/status", Map.of("status", "INACTIVE")).status())
                .isEqualTo(200);
        UUID carlos = createBarber(shop.owner(), "Carlos");
        assertThat(shop.owner().put("/api/barbers/" + shop.barberB() + "/status", Map.of("status", "ACTIVE")).code())
                .isEqualTo("PLAN_LIMIT_REACHED");
        assertThat(carlos).isNotNull();

        assertThat(shop.owner().post("/api/team/invitations", Map.of("fullName", "Gerente", "role", "MANAGER",
                "email", unique("g") + "@teste.com")).status()).isEqualTo(201);
        ApiClient.Response extra = shop.owner().post("/api/team/invitations", Map.of("fullName", "Outro", "role", "MANAGER",
                "email", unique("g") + "@teste.com"));
        assertThat(extra.code()).isEqualTo("PLAN_LIMIT_REACHED");

        JsonNode limits = shop.owner().get("/api/plan").json().path("limits");
        assertThat(limits.path("maxBarbers").asInt()).isEqualTo(2);
        assertThat(limits.path("activeBarbers").asLong()).isEqualTo(2);
        assertThat(limits.path("maxStaffUsers").asInt()).isEqualTo(2);
        assertThat(limits.path("staffUsers").asLong()).isEqualTo(2);
        assertThat(limits.path("whatsappEnabled").asBoolean()).isFalse();

        // Plano sem WhatsApp: as notificações por e-mail não dependem do plano.
        ApiClient.Response created = shop.owner().post("/api/customers", Map.of("name", "Cliente Sem Plano",
                "phone", uniquePhone(), "email", unique("c") + "@teste.com"));
        UUID customer = UUID.fromString(created.json().path("id").asString());
        assertThat(staffBooking(shop.owner(), customer, shop.serviceId(), shop.barberA(), futureDate(), "10:00").status())
                .isEqualTo(201);
        Integer queued = ownerJdbc().queryForObject("select count(*) from notification_outbox where tenant_id = ?",
                Integer.class, shop.tenant().tenantId());
        assertThat(queued).isEqualTo(1);
    }

    @Test
    void plansAreManagedByThePlatform() {
        ApiClient admin = superAdmin();
        String code = unique("pro");
        UUID id = createPlan(admin, code, null, 10, true);
        assertThat(admin.post("/api/admin/plans", planBody(code, null, null, true)).code()).isEqualTo("PLAN_CODE_TAKEN");
        assertThat(admin.post("/api/admin/plans", planBody("Inválido!", null, null, true)).status()).isEqualTo(400);

        Map<String, Object> update = new HashMap<>();
        update.put("terms", terms("Profissional", 5, 10, true));
        update.put("active", true);
        JsonNode updated = admin.put("/api/admin/plans/" + id, update).json();
        assertThat(updated.path("name").asString()).isEqualTo("Profissional");
        assertThat(updated.path("maxBarbers").asInt()).isEqualTo(5);

        String previousDefault = defaultPlanCode();
        assertThat(admin.post("/api/admin/plans/" + id + "/default", Map.of()).json().path("defaultPlan").asBoolean())
                .isTrue();
        try {
            JsonNode plan = registerTenant().owner().get("/api/plan").json();
            assertThat(plan.path("plan").path("code").asString()).isEqualTo(code);
            update.put("active", false);
            assertThat(admin.put("/api/admin/plans/" + id, update).code()).isEqualTo("DEFAULT_PLAN_REQUIRED");
        } finally {
            UUID previous = planIdByCode(admin, previousDefault);
            admin.post("/api/admin/plans/" + previous + "/default", Map.of());
        }
        update.put("active", false);
        assertThat(admin.put("/api/admin/plans/" + id, update).json().path("active").asBoolean()).isFalse();
        assertThat(admin.post("/api/admin/plans/" + id + "/default", Map.of()).code()).isEqualTo("PLAN_INACTIVE");
    }

    @Test
    void listingDetailAndOverviewShowUsageWithoutSensitiveData() {
        ApiClient admin = superAdmin();
        Shop shop = openShop();
        UUID customer = createCustomer(shop.owner(), "Cliente Contado");
        assertThat(staffBooking(shop.owner(), customer, shop.serviceId(), shop.barberA(), futureDate(), "09:00").status())
                .isEqualTo(201);

        JsonNode page = admin.get("/api/admin/tenants?q=" + shop.slug()).json();
        assertThat(page.path("totalItems").asLong()).isEqualTo(1);
        JsonNode row = page.path("items").get(0);
        assertThat(row.path("usage").path("activeUsers").asLong()).isEqualTo(1);
        assertThat(row.path("usage").path("activeBarbers").asLong()).isEqualTo(2);
        assertThat(row.path("usage").path("appointments").asLong()).isEqualTo(1);
        assertThat(row.path("usage").path("appointmentsLast30Days").asLong()).isEqualTo(1);
        assertThat(row.path("subscription").path("plan").path("name").asString()).isNotBlank();

        JsonNode detail = admin.get("/api/admin/tenants/" + shop.tenant().tenantId()).json();
        assertThat(detail.path("owners").get(0).path("email").asString()).isEqualTo(shop.tenant().ownerEmail());
        assertThat(detail.path("limits").path("activeBarbers").asLong()).isEqualTo(2);
        JsonNode members = admin.get("/api/admin/tenants/" + shop.tenant().tenantId() + "/users").json();
        assertThat(members.size()).isEqualTo(1);
        assertThat(members.get(0).path("role").asString()).isEqualTo("OWNER");
        String all = detail.toString() + members;
        assertThat(all).doesNotContainIgnoringCase("passwordHash").doesNotContain("$argon2").doesNotContain("Cliente Contado");

        Map<String, Object> profile = new HashMap<>();
        profile.put("tradeName", "Barbearia Renomeada");
        profile.put("city", "Campinas");
        profile.put("state", "sp");
        ApiClient.Response edited = admin.put("/api/admin/tenants/" + shop.tenant().tenantId(), profile);
        assertThat(edited.status()).as("%s", edited.json()).isEqualTo(200);
        assertThat(edited.json().path("profile").path("tradeName").asString()).isEqualTo("Barbearia Renomeada");
        assertThat(edited.json().path("profile").path("state").asString()).isEqualTo("SP");
        assertThat(shop.owner().get("/api/tenant").json().path("tradeName").asString()).isEqualTo("Barbearia Renomeada");

        JsonNode overview = admin.get("/api/admin/overview").json();
        assertThat(overview.path("tenantsByStatus").path("ACTIVE").asLong()).isGreaterThanOrEqualTo(1);
        assertThat(overview.path("tenantsLast30Days").asLong()).isGreaterThanOrEqualTo(1);
        assertThat(overview.path("appointmentsLast30Days").asLong()).isGreaterThanOrEqualTo(1);
        assertThat(overview.path("plans").size()).isGreaterThanOrEqualTo(1);
        assertThat(overview.path("latestTenants").size()).isBetween(1, 5);
    }

    @Test
    void bootstrapCreatesTheFirstPlatformAdminOnlyOnceAndNeverPromotesExistingAccounts() {
        String email = unique("raiz") + "@plataforma.com";
        PlatformAdminBootstrap bootstrap = new PlatformAdminBootstrap(email, "Admin Raiz", users, passwordEncoder,
                passwords, audit, tx);
        bootstrap.run(null);
        bootstrap.run(null);
        assertThat(ownerJdbc().queryForObject("select count(*) from users where email = ? and platform_role = 'SUPER_ADMIN'",
                Integer.class, email)).isEqualTo(1);
        assertThat(mail.countTo(email)).isEqualTo(1);
        Matcher m = TOKEN.matcher(mail.lastTo(email).orElseThrow().textBody());
        assertThat(m.find()).isTrue();
        assertThat(newClient().post("/api/auth/password/reset", Map.of("token", m.group(1), "newPassword", "AdminForte123"))
                .status()).isEqualTo(204);
        assertThat(login(email, "AdminForte123").get("/api/admin/overview").status()).isEqualTo(200);

        RegisteredTenant t = registerTenant();
        new PlatformAdminBootstrap(t.ownerEmail(), "X", users, passwordEncoder, passwords, audit, tx).run(null);
        assertThat(ownerJdbc().queryForObject("select platform_role from users where email = ?", String.class,
                t.ownerEmail())).isNull();
    }

    // ------------------------------------------------------------------ apoio

    private static Map<String, Object> createBody(String slug, String email, UUID planId, String status) {
        Map<String, Object> body = new HashMap<>();
        body.put("barbershopName", "Barbearia Criada");
        body.put("slug", slug);
        body.put("phone", "(11) 3333-4444");
        body.put("ownerName", "Dono Criado");
        body.put("email", email);
        body.put("planId", planId);
        body.put("subscriptionStatus", status);
        return body;
    }

    private static Map<String, Object> terms(String name, Integer maxBarbers, Integer maxStaff, boolean whatsapp) {
        Map<String, Object> terms = new HashMap<>();
        terms.put("name", name);
        terms.put("priceCents", 9900);
        terms.put("maxBarbers", maxBarbers);
        terms.put("maxStaffUsers", maxStaff);
        terms.put("whatsappEnabled", whatsapp);
        return terms;
    }

    private static Map<String, Object> planBody(String code, Integer maxBarbers, Integer maxStaff, boolean whatsapp) {
        return Map.of("code", code, "terms", terms("Plano " + code, maxBarbers, maxStaff, whatsapp));
    }

    private static UUID createPlan(ApiClient admin, String code, Integer maxBarbers, Integer maxStaff, boolean whatsapp) {
        ApiClient.Response res = admin.post("/api/admin/plans", planBody(code, maxBarbers, maxStaff, whatsapp));
        assertThat(res.status()).as("%s", res.json()).isEqualTo(201);
        return UUID.fromString(res.json().path("id").asString());
    }

    private static UUID planIdByCode(ApiClient admin, String code) {
        for (JsonNode p : admin.get("/api/admin/plans").json().values()) {
            if (p.path("code").asString().equals(code)) {
                return UUID.fromString(p.path("id").asString());
            }
        }
        throw new AssertionError("plano " + code);
    }

    private static String defaultPlanCode() {
        return ownerJdbc().queryForObject("select code from subscription_plans where is_default", String.class);
    }

    private static long auditCount(UUID tenantId, String action) {
        return ownerJdbc().queryForObject("select count(*) from audit_logs where tenant_id = ? and action = ?",
                Long.class, tenantId, action);
    }

    private static Map<String, Object> publicBooking(UUID serviceId) {
        Map<String, Object> body = new HashMap<>();
        body.put("serviceId", serviceId);
        body.put("date", futureDate().toString());
        body.put("time", "11:00");
        body.put("name", "Visitante");
        body.put("phone", uniquePhone());
        body.put("email", "visitante@teste.com");
        body.put("requestId", UUID.randomUUID());
        return body;
    }
}
