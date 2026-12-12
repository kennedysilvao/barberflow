package br.com.barberflow.shared.tenancy;

import jakarta.persistence.EntityManagerFactory;
import java.sql.PreparedStatement;
import java.util.UUID;
import org.hibernate.Session;
import org.springframework.orm.jpa.EntityManagerHolder;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Gerenciador de transações que repassa o contexto de isolamento ao PostgreSQL
 * no início de cada transação, para que as políticas de Row Level Security
 * sejam aplicadas.
 *
 * <p>{@code set_config(..., true)} vale apenas até o fim da transação, então a
 * conexão volta "limpa" ao pool.
 */
public class TenantAwareJpaTransactionManager extends JpaTransactionManager {

    private static final String SET_CONTEXT_SQL =
            "select set_config('app.tenant_id', ?, true), set_config('app.system', ?, true)";

    public TenantAwareJpaTransactionManager(EntityManagerFactory emf) {
        super(emf);
    }

    @Override
    protected void doBegin(Object transaction, TransactionDefinition definition) {
        super.doBegin(transaction, definition);
        EntityManagerHolder holder =
                (EntityManagerHolder) TransactionSynchronizationManager.getResource(obtainEntityManagerFactory());
        if (holder == null) {
            throw new IllegalStateException("EntityManager não vinculado à transação");
        }
        String tenantId = TenantContext.currentTenantId().map(UUID::toString).orElse("");
        String system = TenantContext.isSystem() ? "on" : "off";
        holder.getEntityManager().unwrap(Session.class).doWork(connection -> {
            try (PreparedStatement ps = connection.prepareStatement(SET_CONTEXT_SQL)) {
                ps.setString(1, tenantId);
                ps.setString(2, system);
                ps.execute();
            }
        });
    }
}
