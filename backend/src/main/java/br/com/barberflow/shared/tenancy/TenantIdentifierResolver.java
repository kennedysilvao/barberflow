package br.com.barberflow.shared.tenancy;

import java.util.UUID;
import org.hibernate.context.spi.CurrentTenantIdentifierResolver;

/**
 * Informa ao Hibernate qual tenant usar no filtro automático das entidades com
 * {@code @TenantId}.
 *
 * <ul>
 *   <li>Contexto de tenant: o próprio ID.</li>
 *   <li>Contexto de sistema: {@link #ROOT}, que o Hibernate trata como "root"
 *       (sem filtro).</li>
 *   <li>Sem contexto: {@link #NONE}, um ID que não pertence a nenhum tenant
 *       (nenhuma linha é retornada: falha fechada).</li>
 * </ul>
 */
public class TenantIdentifierResolver implements CurrentTenantIdentifierResolver<UUID> {

    public static final UUID ROOT = new UUID(0L, 0L);
    public static final UUID NONE = new UUID(-1L, -1L);

    @Override
    public UUID resolveCurrentTenantIdentifier() {
        if (TenantContext.isSystem()) {
            return ROOT;
        }
        return TenantContext.currentTenantId().orElse(NONE);
    }

    @Override
    public boolean validateExistingCurrentSessions() {
        return false;
    }

    @Override
    public boolean isRoot(UUID tenantId) {
        return ROOT.equals(tenantId);
    }
}
