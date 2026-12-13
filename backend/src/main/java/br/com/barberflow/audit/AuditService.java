package br.com.barberflow.audit;

import br.com.barberflow.shared.security.CurrentUser;
import br.com.barberflow.shared.tenancy.TenantContext;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Registra eventos administrativos na transação corrente (o evento só existe se a
 * operação for confirmada). Nunca inclua senhas, tokens ou dados pessoais em details.
 */
@Service
public class AuditService {

    private final AuditLogRepository repository;

    public AuditService(AuditLogRepository repository) {
        this.repository = repository;
    }

    /** Evento do tenant e do usuário do contexto atual. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void record(String action, String entityType, UUID entityId, Map<String, Object> details) {
        UUID tenantId = TenantContext.currentTenantId().orElse(null);
        UUID actor = CurrentUser.find().map(u -> u.userId()).orElse(null);
        repository.save(new AuditLog(tenantId, actor, action, entityType, entityId, details));
    }

    /** Evento com tenant e ator explícitos (uso em contexto de sistema: cadastro, login). */
    @Transactional(propagation = Propagation.MANDATORY)
    public void recordFor(UUID tenantId, UUID actorUserId, String action, String entityType, UUID entityId,
                          Map<String, Object> details) {
        repository.save(new AuditLog(tenantId, actorUserId, action, entityType, entityId, details));
    }

    /** Retenção: apaga eventos anteriores ao corte. Só em contexto de sistema. */
    @Transactional(propagation = Propagation.MANDATORY)
    public int purgeBefore(Instant cutoff) {
        return repository.deleteOlderThan(cutoff);
    }
}
