package br.com.barberflow.shared.tenancy;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marca classes autorizadas a executar código em contexto de sistema (sem filtro
 * de tenant). Um teste de arquitetura garante que apenas classes com esta anotação
 * chamem {@link TenantTransactions#inSystem}. O motivo deve ser explicado em {@link #value()}.
 */
@Documented
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.TYPE)
public @interface SystemAccess {

    /** Justificativa para o acesso sem filtro de tenant. */
    String value();
}
