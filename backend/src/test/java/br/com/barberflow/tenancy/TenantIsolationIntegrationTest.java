package br.com.barberflow.tenancy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import br.com.barberflow.audit.AuditLogRepository;
import br.com.barberflow.shared.tenancy.TenantTransactions;
import br.com.barberflow.support.ApiClient;
import br.com.barberflow.support.IntegrationTest;
import br.com.barberflow.tenant.TenantRepository;
import br.com.barberflow.user.TenantRole;
import br.com.barberflow.user.TenantUser;
import br.com.barberflow.user.TenantUserRepository;
import br.com.barberflow.user.UserRepository;
import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * Prova que uma barbearia não acessa dados de outra, em cada camada:
 * API (troca manual de IDs), filtro do Hibernate e Row Level Security.
 */
class TenantIsolationIntegrationTest extends IntegrationTest {

    @Autowired TenantTransactions tx;
    @Autowired TenantUserRepository memberships;
    @Autowired TenantRepository tenants;
    @Autowired UserRepository users;
    @Autowired AuditLogRepository auditLogs;
    @Autowired EntityManager entityManager;

    @Nested
    class ViaApi {

        @Test
        void cannotReadAnotherTenantsMemberByChangingTheId() {
            RegisteredTenant a = registerTenant();
            RegisteredTenant b = registerTenant();

            ApiClient.Response res = a.owner().get("/api/team/" + b.ownerMembershipId());
            assertThat(res.status()).isEqualTo(404);
            assertThat(a.owner().get("/api/team/" + a.ownerMembershipId()).status()).isEqualTo(200);
        }

        @Test
        void listsOnlyOwnTeam() {
            RegisteredTenant a = registerTenant();
            RegisteredTenant b = registerTenant();
            addMember(b.tenantId(), unique("b-barbeiro") + "@teste.com", "BARBER");

            ApiClient.Response res = a.owner().get("/api/team");
            assertThat(res.json().size()).isEqualTo(1);
            assertThat(res.json().get(0).path("id").asString()).isEqualTo(a.ownerMembershipId().toString());
        }

        @Test
        void updatesOnlyOwnTenantIgnoringIdsInPayload() {
            RegisteredTenant a = registerTenant();
            RegisteredTenant b = registerTenant();

            ApiClient.Response res = a.owner().put("/api/tenant",
                    Map.of("id", b.tenantId().toString(), "tradeName", "Alterado por A"));
            assertThat(res.status()).isEqualTo(200);
            assertThat(res.json().path("id").asString()).isEqualTo(a.tenantId().toString());

            ApiClient.Response bView = b.owner().get("/api/tenant");
            assertThat(bView.json().path("tradeName").asString()).isNotEqualTo("Alterado por A");
        }

        @Test
        void tenantIdHeaderOrQueryIsIgnored() {
            RegisteredTenant a = registerTenant();
            RegisteredTenant b = registerTenant();
            ApiClient.Response res = a.owner().get("/api/tenant?tenantId=" + b.tenantId());
            assertThat(res.json().path("id").asString()).isEqualTo(a.tenantId().toString());
        }
    }

    @Nested
    class ViaHibernateFilter {

        @Test
        void findByIdOfAnotherTenantReturnsEmpty() {
            RegisteredTenant a = registerTenant();
            RegisteredTenant b = registerTenant();

            boolean visible = tx.inTenant(a.tenantId(), () -> memberships.findById(b.ownerMembershipId()).isPresent());
            assertThat(visible).isFalse();
        }

        @Test
        void filterWorksEvenWithRowLevelSecurityDisabled() {
            RegisteredTenant a = registerTenant();
            registerTenant();

            // Desliga o RLS dentro da transação (app.system=on): só o filtro do Hibernate resta.
            List<UUID> tenantIds = tx.inTenant(a.tenantId(), () -> {
                entityManager.createNativeQuery("select set_config('app.system', 'on', true)").getSingleResult();
                return memberships.findAll().stream().map(TenantUser::getTenantId).distinct().toList();
            });
            assertThat(tenantIds).containsExactly(a.tenantId());
        }

        @Test
        void cannotInsertRowForAnotherTenant() {
            RegisteredTenant a = registerTenant();
            RegisteredTenant b = registerTenant();

            assertThatThrownBy(() -> tx.inTenant(a.tenantId(), () -> {
                var user = users.findById(a.ownerUserId()).orElseThrow();
                return memberships.saveAndFlush(new TenantUser(b.tenantId(), user, TenantRole.MANAGER));
            })).isInstanceOf(RuntimeException.class);

            Integer count = ownerJdbc().queryForObject(
                    "select count(*) from tenant_users where tenant_id = ?", Integer.class, b.tenantId());
            assertThat(count).isEqualTo(1);
        }

        @Test
        void noContextSeesNothing() {
            registerTenant();
            List<TenantUser> all = memberships.findAll();
            assertThat(all).isEmpty();
        }
    }

    @Nested
    class Audit {

        @Test
        void auditTrailIsScopedToTenant() {
            RegisteredTenant a = registerTenant();
            RegisteredTenant b = registerTenant();
            a.owner().put("/api/tenant", Map.of("tradeName", "Auditada"));

            List<String> actions = tx.inTenant(a.tenantId(),
                    () -> auditLogs.findByTenantIdOrderByCreatedAtDesc(b.tenantId()).stream()
                            .map(l -> l.getAction()).toList());
            assertThat(actions).as("A não enxerga auditoria de B").isEmpty();

            List<String> own = tx.inTenant(a.tenantId(),
                    () -> auditLogs.findByTenantIdOrderByCreatedAtDesc(a.tenantId()).stream()
                            .map(l -> l.getAction()).toList());
            assertThat(own).contains("TENANT_PROFILE_UPDATED", "TENANT_REGISTERED");
        }
    }
}
