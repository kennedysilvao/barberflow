package br.com.barberflow.shared.tenancy;

import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Executa código em uma transação NOVA com um contexto de isolamento explícito.
 *
 * <p>Sempre abre transação nova ({@code REQUIRES_NEW}) porque o tenant da sessão do
 * Hibernate e as variáveis de RLS do PostgreSQL são fixados no início da transação.
 */
@Component
public class TenantTransactions {

    private final TransactionTemplate template;

    public TenantTransactions(PlatformTransactionManager transactionManager) {
        this.template = new TransactionTemplate(transactionManager);
        this.template.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    /**
     * Executa sem filtro de tenant. Restrito a classes anotadas com {@link SystemAccess}
     * (verificado por teste de arquitetura).
     */
    public <T> T inSystem(Supplier<T> work) {
        return run(new TenantContext.SystemScope(), work);
    }

    /** Executa no contexto do tenant informado. */
    public <T> T inTenant(UUID tenantId, Supplier<T> work) {
        return run(new TenantContext.TenantScope(tenantId), work);
    }

    private <T> T run(TenantContext.Scope scope, Supplier<T> work) {
        TenantContext.Scope previous = TenantContext.get();
        TenantContext.set(scope);
        try {
            return template.execute(status -> work.get());
        } finally {
            TenantContext.set(previous);
        }
    }
}
