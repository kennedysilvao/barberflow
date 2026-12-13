package br.com.barberflow.privacy;

import br.com.barberflow.audit.AuditService;
import br.com.barberflow.auth.PasswordResetService;
import br.com.barberflow.notification.NotificationService;
import br.com.barberflow.shared.tenancy.SystemAccess;
import br.com.barberflow.shared.tenancy.TenantTransactions;
import br.com.barberflow.team.TeamService;
import br.com.barberflow.whatsapp.WhatsAppService;
import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Política de retenção (LGPD): uma vez por dia apaga o que passou do prazo em
 * todas as barbearias. Prazos em {@code app.privacy} (ver docs/security.md).
 * Clientes não são apagados automaticamente: a exclusão é por solicitação.
 * Idempotente; com várias instâncias, rodar duas vezes não causa problema.
 */
@Component
@SystemAccess("A limpeza por prazo vale para todas as barbearias e roda sem sessão.")
public class RetentionJob {

    private static final Logger log = LoggerFactory.getLogger(RetentionJob.class);

    private final PrivacyProperties properties;
    private final WhatsAppService whatsApp;
    private final NotificationService notifications;
    private final PasswordResetService passwords;
    private final TeamService team;
    private final AuditService audit;
    private final DataDeletionRequestRepository requests;
    private final TenantTransactions tx;
    private final Clock clock;

    public RetentionJob(PrivacyProperties properties, WhatsAppService whatsApp, NotificationService notifications,
                        PasswordResetService passwords, TeamService team, AuditService audit,
                        DataDeletionRequestRepository requests, TenantTransactions tx, Clock clock) {
        this.properties = properties;
        this.whatsApp = whatsApp;
        this.notifications = notifications;
        this.passwords = passwords;
        this.team = team;
        this.audit = audit;
        this.requests = requests;
        this.tx = tx;
        this.clock = clock;
    }

    @Scheduled(cron = "${app.privacy.retention-cron:0 30 3 * * *}", zone = "America/Sao_Paulo")
    public void scheduled() {
        if (!properties.retentionEnabled()) {
            return;
        }
        try {
            Map<String, Integer> removed = purge(clock.instant());
            log.info("Retenção de dados: {}", removed);
        } catch (RuntimeException e) {
            log.error("Falha na limpeza de dados por prazo", e);
        }
    }

    /** @return quantidade apagada por tipo de registro */
    public Map<String, Integer> purge(Instant now) {
        return tx.inSystem(() -> {
            Map<String, Integer> removed = new LinkedHashMap<>();
            removed.put("whatsappMessages", whatsApp.purgeMessagesBefore(now.minus(properties.whatsappMessages())));
            removed.put("conversations", whatsApp.purgeConversationsBefore(now.minus(properties.conversations())));
            removed.put("outbox", notifications.purgeFinishedBefore(now.minus(properties.finishedOutbox())));
            removed.put("passwordResetTokens", passwords.purgeExpiredBefore(now.minus(properties.expiredTokens())));
            removed.put("invitations", team.purgeInvitationsBefore(now.minus(properties.expiredTokens())));
            Instant auditCutoff = now.minus(properties.auditLogs());
            removed.put("deletionRequests", requests.deleteResolvedBefore(auditCutoff));
            removed.put("auditLogs", audit.purgeBefore(auditCutoff));
            return removed;
        });
    }
}
