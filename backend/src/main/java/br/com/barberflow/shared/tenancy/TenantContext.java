package br.com.barberflow.shared.tenancy;

import java.util.Optional;
import java.util.UUID;

/**
 * Contexto de isolamento da thread atual.
 *
 * <p>Há três estados possíveis:
 * <ul>
 *   <li><b>tenant</b>: requisição autenticada de um usuário de barbearia. O ID vem
 *       sempre da sessão validada no backend, nunca de parâmetros da requisição.</li>
 *   <li><b>system</b>: operação de sistema que precisa enxergar dados de vários
 *       tenants (login, cadastro, rotas públicas, workers). Só pode ser aberta por
 *       {@link TenantTransactions#inSystem} em classes anotadas com {@link SystemAccess}.</li>
 *   <li><b>vazio</b>: nenhum dado de tenant é visível (falha fechada).</li>
 * </ul>
 *
 * <p>O contexto deve ser definido ANTES de a transação começar: é no início da
 * transação que o Hibernate resolve o tenant da sessão e que o PostgreSQL recebe
 * {@code app.tenant_id}/{@code app.system} para as políticas de RLS.
 */
public final class TenantContext {

    sealed interface Scope permits TenantScope, SystemScope {}

    record TenantScope(UUID tenantId) implements Scope {}

    record SystemScope() implements Scope {}

    private static final ThreadLocal<Scope> CURRENT = new ThreadLocal<>();

    private TenantContext() {}

    public static Optional<UUID> currentTenantId() {
        return CURRENT.get() instanceof TenantScope(UUID id) ? Optional.of(id) : Optional.empty();
    }

    /** ID do tenant atual; falha se a thread não estiver em contexto de tenant. */
    public static UUID requireTenantId() {
        return currentTenantId().orElseThrow(() ->
                new IllegalStateException("Operação exige contexto de tenant"));
    }

    public static boolean isSystem() {
        return CURRENT.get() instanceof SystemScope;
    }

    static Scope get() {
        return CURRENT.get();
    }

    static void set(Scope scope) {
        if (scope == null) {
            CURRENT.remove();
        } else {
            CURRENT.set(scope);
        }
    }

    /** Usado pelo filtro de segurança ao iniciar uma requisição autenticada. */
    public static void enterTenant(UUID tenantId) {
        CURRENT.set(new TenantScope(tenantId));
    }

    public static void clear() {
        CURRENT.remove();
    }
}
