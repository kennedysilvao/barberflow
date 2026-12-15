package br.com.barberflow.notification;

import br.com.barberflow.appointment.Appointment;
import br.com.barberflow.appointment.AppointmentService;
import br.com.barberflow.appointment.AppointmentService.AppointmentView;
import br.com.barberflow.appointment.AppointmentStatus;
import br.com.barberflow.shared.mail.EmailDeliveryException;
import br.com.barberflow.shared.mail.EmailSender;
import br.com.barberflow.shared.mail.EmailSender.EmailMessage;
import br.com.barberflow.shared.tenancy.SystemAccess;
import br.com.barberflow.shared.tenancy.TenantTransactions;
import br.com.barberflow.tenant.TenantService;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;

/**
 * Envia as notificações da outbox por e-mail.
 *
 * <ol>
 *   <li>Reserva um lote vencido ({@code FOR UPDATE SKIP LOCKED}) e marca como
 *       PROCESSING com prazo de reserva. Várias instâncias podem rodar juntas.</li>
 *   <li>Para cada uma, no contexto da barbearia: confere se ainda vale (status e
 *       horário do agendamento, e-mail do cliente, mensagem ativa) e monta o e-mail
 *       com os dados ATUAIS.</li>
 *   <li>Envia fora de transação (um SMTP lento não segura conexões do banco) e
 *       registra o resultado: enviada, nova tentativa (com espera crescente e limite
 *       de tentativas) ou falha definitiva (endereço recusado).</li>
 * </ol>
 * Notificações nunca ficam em ciclo infinito: as tentativas são limitadas e tudo
 * expira quando o horário do agendamento passa.
 */
@Component
@SystemAccess("A fila de envio é única para todas as barbearias; cada envio roda no contexto da sua barbearia.")
public class NotificationDispatcher {

    private static final Logger log = LoggerFactory.getLogger(NotificationDispatcher.class);

    private record Claim(UUID id, UUID tenantId) {}

    enum Outcome { SENT, RETRY, FAILED }

    private record Result(Outcome outcome, String detail) {}

    private final TenantTransactions tx;
    private final OutboxRepository outbox;
    private final NotificationService notifications;
    private final AppointmentService appointments;
    private final TenantService tenants;
    private final NotificationMailer mailer;
    private final EmailSender email;
    private final NotificationProperties properties;

    public NotificationDispatcher(TenantTransactions tx, OutboxRepository outbox, NotificationService notifications,
                                  AppointmentService appointments, TenantService tenants, NotificationMailer mailer,
                                  EmailSender email, NotificationProperties properties) {
        this.tx = tx;
        this.outbox = outbox;
        this.notifications = notifications;
        this.appointments = appointments;
        this.tenants = tenants;
        this.mailer = mailer;
        this.email = email;
        this.properties = properties;
    }

    /** Processa um lote vencido até {@code now}. @return quantas notificações foram processadas */
    public int dispatch(Instant now) {
        List<Claim> claims = tx.inSystem(() -> {
            List<OutboxEntry> due = outbox.claimDue(now, OutboxStatus.PENDING, OutboxStatus.PROCESSING,
                    PageRequest.of(0, properties.batchSize()));
            due.forEach(e -> e.lease(now.plus(properties.lease())));
            return due.stream().map(e -> new Claim(e.getId(), e.getTenantId())).toList();
        });
        for (Claim claim : claims) {
            try {
                process(claim, now);
            } catch (RuntimeException e) {
                log.error("Falha inesperada ao processar notificação {} da barbearia {}", claim.id(), claim.tenantId(), e);
                settleIn(claim, new Result(Outcome.RETRY, "Erro interno ao enviar"), now);
            }
        }
        return claims.size();
    }

    private void process(Claim claim, Instant now) {
        EmailMessage message = tx.inTenant(claim.tenantId(), () -> {
            OutboxEntry entry = outbox.findById(claim.id()).orElse(null);
            if (entry == null || entry.getStatus() != OutboxStatus.PROCESSING) {
                return null;
            }
            return plan(entry, now);
        });
        if (message == null) {
            return;
        }
        Result result;
        try {
            email.deliver(message);
            result = new Result(Outcome.SENT, null);
        } catch (EmailDeliveryException e) {
            log.warn("Envio de e-mail falhou: tenant={} notificacao={} definitivo={}", claim.tenantId(), claim.id(),
                    e.isPermanent());
            result = new Result(e.isPermanent() ? Outcome.FAILED : Outcome.RETRY, e.getMessage());
        }
        settleIn(claim, result, now);
    }

    private void settleIn(Claim claim, Result result, Instant now) {
        tx.inTenant(claim.tenantId(), () -> {
            outbox.findById(claim.id()).ifPresent(entry -> settle(entry, result, now));
            return null;
        });
    }

    /** Confere se a notificação ainda vale e monta o e-mail; caso contrário, descarta com o motivo. */
    private EmailMessage plan(OutboxEntry entry, Instant now) {
        AppointmentView view = appointments.findInternal(entry.getAppointmentId()).orElse(null);
        SkipReason skip = skipReason(entry, view, now);
        if (skip != null) {
            entry.skip(skip, now);
            return null;
        }
        Appointment a = view.appointment();
        return mailer.build(entry.getKind(), recipient(view), tenants.current(),
                new NotificationMailer.Details(view.customer().getName(), a.getServiceName(), view.barber().getName(),
                        a.getStartsAt(), view.zone()));
    }

    private static String recipient(AppointmentView view) {
        return view.customer() == null || view.customer().isAnonymized() ? null
                : view.appointment().notificationEmail(view.customer().getEmail());
    }

    private SkipReason skipReason(OutboxEntry entry, AppointmentView view, Instant now) {
        if (view == null) {
            return SkipReason.NOT_FOUND;
        }
        if (!tenants.current().isActive()) {
            return SkipReason.ACCOUNT_BLOCKED;
        }
        Appointment a = view.appointment();
        if (!a.getStartsAt().isAfter(now)) {
            return SkipReason.EXPIRED;
        }
        boolean current = switch (entry.getKind()) {
            case CONFIRMATION, REMINDER -> a.getStatus() == AppointmentStatus.CONFIRMED
                    && a.getStartsAt().equals(entry.getExpectedStartsAt());
            case RESCHEDULE -> a.getStatus().isOpen() && a.getStartsAt().equals(entry.getExpectedStartsAt());
            case CANCELLATION -> a.getStatus() == AppointmentStatus.CANCELLED;
        };
        if (!current) {
            return SkipReason.STALE;
        }
        if (!notifications.preferences().enabled(entry.getKind())) {
            return SkipReason.DISABLED;
        }
        if (recipient(view) == null) {
            return SkipReason.NO_EMAIL;
        }
        return null;
    }

    private void settle(OutboxEntry entry, Result result, Instant now) {
        switch (result.outcome()) {
            case SENT -> entry.sent(now);
            case FAILED -> entry.failed(result.detail(), now);
            case RETRY -> {
                if (entry.getAttempts() + 1 >= properties.maxAttempts()) {
                    entry.failed(result.detail(), now);
                } else {
                    entry.retryAt(now.plus(properties.retryDelay(entry.getAttempts() + 1)), result.detail());
                }
            }
        }
    }
}
