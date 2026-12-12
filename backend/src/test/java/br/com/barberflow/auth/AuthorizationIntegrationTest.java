package br.com.barberflow.auth;

import static org.assertj.core.api.Assertions.assertThat;

import br.com.barberflow.support.ApiClient;
import br.com.barberflow.support.IntegrationTest;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class AuthorizationIntegrationTest extends IntegrationTest {

    private static final Map<String, Object> PROFILE = Map.of("tradeName", "Novo Nome");

    @Test
    void ownerCanManageTenantAndTeam() {
        RegisteredTenant t = registerTenant();
        assertThat(t.owner().put("/api/tenant", PROFILE).status()).isEqualTo(200);
        assertThat(t.owner().get("/api/team").status()).isEqualTo(200);
    }

    @Test
    void managerSeesTeamButCannotEditTenant() {
        RegisteredTenant t = registerTenant();
        String email = unique("gerente") + "@teste.com";
        addMember(t.tenantId(), email, "MANAGER");
        ApiClient manager = login(email, DEFAULT_PASSWORD);

        assertThat(manager.get("/api/tenant").status()).isEqualTo(200);
        assertThat(manager.get("/api/team").status()).isEqualTo(200);
        assertThat(manager.put("/api/tenant", PROFILE).status()).isEqualTo(403);
    }

    @Test
    void barberCannotAccessAdministrativeEndpoints() {
        RegisteredTenant t = registerTenant();
        String email = unique("barbeiro") + "@teste.com";
        addMember(t.tenantId(), email, "BARBER");
        ApiClient barber = login(email, DEFAULT_PASSWORD);

        assertThat(barber.get("/api/tenant").status()).isEqualTo(200);
        assertThat(barber.get("/api/team").status()).isEqualTo(403);
        assertThat(barber.put("/api/tenant", PROFILE).status()).isEqualTo(403);
        assertThat(barber.get("/api/me").json().path("permissions").toString())
                .doesNotContain("TENANT_SETTINGS_MANAGE").contains("APPOINTMENTS_OWN");
    }

    @Test
    void tenantUsersCannotReachPlatformAdminArea() {
        RegisteredTenant t = registerTenant();
        assertThat(t.owner().get("/api/admin/tenants").status()).isEqualTo(403);
    }

    @Test
    void superAdminHasNoTenantAccessByDefault() {
        String email = unique("admin") + "@barberflow.com";
        ownerJdbc().update("insert into users (id, email, password_hash, full_name, platform_role) values (?, ?, ?, ?, 'SUPER_ADMIN')",
                UUID.randomUUID(), email, passwordEncoder.encode(DEFAULT_PASSWORD), "Admin");
        ApiClient admin = login(email, DEFAULT_PASSWORD);

        ApiClient.Response me = admin.get("/api/me");
        assertThat(me.json().path("superAdmin").asBoolean()).isTrue();
        assertThat(me.json().path("tenant").isNull()).isTrue();
        assertThat(admin.get("/api/tenant").status()).isEqualTo(403);
        assertThat(admin.get("/api/team").status()).isEqualTo(403);
    }

    @Test
    void roleChangeTakesEffectOnNextRequest() {
        RegisteredTenant t = registerTenant();
        String email = unique("promovido") + "@teste.com";
        UUID membership = addMember(t.tenantId(), email, "BARBER");
        ApiClient member = login(email, DEFAULT_PASSWORD);
        assertThat(member.get("/api/team").status()).isEqualTo(403);

        ownerJdbc().update("update tenant_users set role = 'MANAGER' where id = ?", membership);
        assertThat(member.get("/api/team").status()).isEqualTo(200);
    }

    @Test
    void blockingTenantEndsSessionsAndPreventsLogin() {
        RegisteredTenant t = registerTenant();
        assertThat(t.owner().get("/api/me").status()).isEqualTo(200);

        ownerJdbc().update("update tenants set status = 'BLOCKED' where id = ?", t.tenantId());

        assertThat(t.owner().get("/api/me").status()).isEqualTo(401);
        ApiClient.Response login = newClient().post("/api/auth/login",
                Map.of("email", t.ownerEmail(), "password", DEFAULT_PASSWORD));
        assertThat(login.status()).isEqualTo(403);
        assertThat(login.code()).isEqualTo("ACCOUNT_UNAVAILABLE");
    }

    @Test
    void disablingMembershipEndsSession() {
        RegisteredTenant t = registerTenant();
        String email = unique("desligado") + "@teste.com";
        UUID membership = addMember(t.tenantId(), email, "BARBER");
        ApiClient member = login(email, DEFAULT_PASSWORD);

        ownerJdbc().update("update tenant_users set status = 'DISABLED' where id = ?", membership);
        assertThat(member.get("/api/me").status()).isEqualTo(401);
    }
}
