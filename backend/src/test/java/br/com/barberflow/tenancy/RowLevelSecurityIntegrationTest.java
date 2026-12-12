package br.com.barberflow.tenancy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import br.com.barberflow.support.IntegrationTest;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Testa a última linha de defesa: mesmo com SQL escrito à mão (sem Hibernate), o
 * usuário de runtime só enxerga e altera linhas do tenant definido na transação.
 */
class RowLevelSecurityIntegrationTest extends IntegrationTest {

    private final DriverManagerDataSource appDs = appDataSource();
    private final JdbcTemplate jdbc = new JdbcTemplate(appDs);
    private final TransactionTemplate txTemplate = new TransactionTemplate(new DataSourceTransactionManager(appDs));

    private <T> T asTenant(UUID tenantId, Function<JdbcTemplate, T> work) {
        return txTemplate.execute(s -> {
            jdbc.queryForObject("select set_config('app.tenant_id', ?, true)", String.class, tenantId.toString());
            return work.apply(jdbc);
        });
    }

    @Test
    void withoutContextNoTenantRowIsVisible() {
        registerTenant();
        Integer visible = txTemplate.execute(s -> jdbc.queryForObject("select count(*) from tenant_users", Integer.class));
        Integer tenantsVisible = txTemplate.execute(s -> jdbc.queryForObject("select count(*) from tenants", Integer.class));
        assertThat(visible).isZero();
        assertThat(tenantsVisible).isZero();
    }

    @Test
    void tenantSeesOnlyItsOwnRows() {
        RegisteredTenant a = registerTenant();
        registerTenant();

        List<UUID> memberTenants = asTenant(a.tenantId(),
                j -> j.queryForList("select distinct tenant_id from tenant_users", UUID.class));
        List<UUID> tenantRows = asTenant(a.tenantId(), j -> j.queryForList("select id from tenants", UUID.class));
        assertThat(memberTenants).containsExactly(a.tenantId());
        assertThat(tenantRows).containsExactly(a.tenantId());
    }

    @Test
    void cannotUpdateOrDeleteAnotherTenantsRows() {
        RegisteredTenant a = registerTenant();
        RegisteredTenant b = registerTenant();

        int updated = asTenant(a.tenantId(),
                j -> j.update("update tenants set trade_name = 'invadido' where id = ?", b.tenantId()));
        int deleted = asTenant(a.tenantId(), j -> j.update("delete from tenant_users where tenant_id = ?", b.tenantId()));
        assertThat(updated).isZero();
        assertThat(deleted).isZero();
        assertThat(ownerJdbc().queryForObject("select trade_name from tenants where id = ?", String.class, b.tenantId()))
                .isNotEqualTo("invadido");
    }

    @Test
    void cannotInsertRowsForAnotherTenant() {
        RegisteredTenant a = registerTenant();
        RegisteredTenant b = registerTenant();

        assertThatThrownBy(() -> asTenant(a.tenantId(), j -> j.update(
                "insert into tenant_users (id, tenant_id, user_id, role) values (?, ?, ?, 'MANAGER')",
                UUID.randomUUID(), b.tenantId(), a.ownerUserId())))
                .rootCause().hasMessageContaining("row-level security");
    }

    @Test
    void contextDoesNotLeakBetweenTransactionsOnSameConnection() {
        RegisteredTenant a = registerTenant();
        var singleConnection = new org.springframework.jdbc.datasource.SingleConnectionDataSource(
                appDs.getUrl(), APP_USER, APP_PASSWORD, true);
        JdbcTemplate single = new JdbcTemplate(singleConnection);
        TransactionTemplate tx = new TransactionTemplate(new DataSourceTransactionManager(singleConnection));

        Integer inside = tx.execute(s -> {
            single.queryForObject("select set_config('app.tenant_id', ?, true)", String.class, a.tenantId().toString());
            return single.queryForObject("select count(*) from tenant_users", Integer.class);
        });
        Integer after = tx.execute(s -> single.queryForObject("select count(*) from tenant_users", Integer.class));
        singleConnection.destroy();

        assertThat(inside).isEqualTo(1);
        assertThat(after).as("tenant da transação anterior não pode vazar").isZero();
    }

    @Test
    void runtimeUserCannotBypassRls() {
        Boolean bypass = jdbc.queryForObject(
                "select rolbypassrls or rolsuper from pg_roles where rolname = current_user", Boolean.class);
        Boolean owner = jdbc.queryForObject(
                "select count(*) > 0 from pg_tables where schemaname = 'public' and tableowner = current_user", Boolean.class);
        assertThat(bypass).isFalse();
        assertThat(owner).as("usuário de runtime não pode ser dono de tabelas").isFalse();
    }

    /** Guarda para migrations futuras: toda tabela com tenant_id precisa de RLS e política. */
    @Test
    void everyTenantTableHasRowLevelSecurity() {
        List<String> unprotected = ownerJdbc().queryForList("""
                select c.relname
                  from pg_class c
                  join pg_namespace n on n.oid = c.relnamespace
                 where n.nspname = 'public' and c.relkind = 'r'
                   and (exists (select 1 from information_schema.columns col
                                 where col.table_schema = 'public' and col.table_name = c.relname
                                   and col.column_name = 'tenant_id')
                        or c.relname = 'tenants')
                   and (not c.relrowsecurity
                        or not exists (select 1 from pg_policies p where p.tablename = c.relname))
                """, String.class);
        assertThat(unprotected).isEmpty();
    }
}
