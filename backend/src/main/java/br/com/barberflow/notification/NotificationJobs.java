package br.com.barberflow.notification;

import br.com.barberflow.shared.tenancy.TenantTransactions;
import br.com.barberflow.whatsapp.WhatsAppDirectory;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Processos periódicos: criação de lembretes e envio da fila. Desligáveis por
 * {@code app.notifications.jobs-enabled} (os testes chamam os métodos diretamente).
 */
@Component
@ConditionalOnProperty(name = "app.notifications.jobs-enabled", havingValue = "true", matchIfMissing = true)
public class NotificationJobs {

    private static final Logger log = LoggerFactory.getLogger(NotificationJobs.class);

    private final NotificationPlanner planner;
    private final NotificationDispatcher dispatcher;
    private final WhatsAppDirectory directory;
    private final TenantTransactions tx;
    private final Clock clock;

    public NotificationJobs(NotificationPlanner planner, NotificationDispatcher dispatcher,
                            WhatsAppDirectory directory, TenantTransactions tx, Clock clock) {
        this.planner = planner;
        this.dispatcher = dispatcher;
        this.directory = directory;
        this.tx = tx;
        this.clock = clock;
    }

    @Scheduled(fixedDelayString = "${app.notifications.reminder-interval:PT1M}", initialDelayString = "PT30S")
    public void planReminders() {
        Instant now = clock.instant();
        for (UUID tenantId : directory.tenantsAcceptingNotifications()) {
            try {
                tx.inTenant(tenantId, () -> planner.planReminders(now));
            } catch (DataIntegrityViolationException e) {
                // Outra instância criou o mesmo lembrete ao mesmo tempo: a chave única evitou a duplicata.
                log.debug("Lembrete já criado por outra instância (barbearia {})", tenantId);
            } catch (RuntimeException e) {
                log.error("Falha ao planejar lembretes da barbearia {}", tenantId, e);
            }
        }
    }

    @Scheduled(fixedDelayString = "${app.notifications.dispatch-interval:PT5S}", initialDelayString = "PT20S")
    public void dispatch() {
        try {
            dispatcher.dispatch(clock.instant());
        } catch (RuntimeException e) {
            log.error("Falha ao processar a fila de notificações", e);
        }
    }
}
