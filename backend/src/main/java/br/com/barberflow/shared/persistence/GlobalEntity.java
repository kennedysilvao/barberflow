package br.com.barberflow.shared.persistence;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marca uma entidade que NÃO usa o filtro automático de tenant do Hibernate.
 * Use somente para dados da plataforma (ex.: usuários, a própria barbearia) ou
 * quando o isolamento for garantido de outra forma; explique o motivo em {@link #value()}.
 */
@Documented
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.TYPE)
public @interface GlobalEntity {

    String value();
}
