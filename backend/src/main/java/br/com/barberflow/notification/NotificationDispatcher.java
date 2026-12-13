package br.com.barberflow.notification;

import br.com.barberflow.appointment.Appointment;
import br.com.barberflow.appointment.AppointmentService;
import br.com.barberflow.appointment.AppointmentService.AppointmentView;
import br.com.barberflow.appointment.AppointmentStatus;
import br.com.barberflow.shared.tenancy.SystemAccess;
import br.com.barberflow.shared.tenancy.TenantTransactions;
import br.com.barberflow.subscription.SubscriptionService;
import br.com.barberflow.tenant.TenantService;
import br.com.barberflow.whatsapp.WhatsAppSender;
import br.com.barberflow.whatsapp.WhatsAppSender.OutgoingMessage;
import br.com.barberflow.whatsapp.WhatsAppSender.SendResult;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;

/**
 * Envia as notificações da outbox.
 *
 * <ol>
 *   <li>Reserva um lote vencido ({@code FOR UPDATE SKIP LOCKED}) e marca como
 *       PROCESSING com prazo de reserva. Várias instâncias podem rodar juntas.</li>
 *   <li>Para cada uma, no contexto da barbearia: confere se ainda vale (status e
 *       horário do agendamento, consentimento, mensagem ativa) e monta os parâmetros
 *       com os dados ATUAIS.</li>
 *   <li>Envia fora de transação e registra o resultado: enviada, nova tentativa
 *       (com espera crescente e limite de tentativas), falha definitiva ou espera
 *       pela integração.</li>
 * </ol>
 * Notificações nunca ficam em ciclo infinito: as tentativas são limitadas e tudo
 * expira quando o horário do agendamento passa.
 */
@Component
@SystemAccess("A fila de envio é única para todas as barbearias; cada envio roda no contexto da sua barbearia.")
public class NotificationDispatcher {

    private static final Logger log = LoggerFactory.getLogger(NotificationDispatcher.class);
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");

    private record Claim(UUID id, UUID tenantId) {}

    private record Plan(OutgoingMessage message, boolean lastAttempt) {}

    private final TenantTransactions tx;
    private final OutboxRepository outbox;
    private final NotificationService notifications;
    private final AppointmentService appointments;
    private final TenantService tenants;
    private final WhatsAppSender sender;
    private final NotificationProperties properties;
    private final Clock clock;
    private final SubscriptionService subscriptions;

    public NotificationDispatcher(TenantTransactions tx, OutboxRepository outbox, NotificationService notifications,
                                  AppointmentService appointments, TenantService tenants, WhatsAppSender sender,
                                  NotificationProperties properties, Clock clock,
                SubscriptionService subscriptions) {
        this.subscriptions = subscriptions;
        this.tx = tx;
        this.outbox = outbox;
        this.notifications = notifications;
        this.appointments = appointments;
        this.tenants = tenants;
        this.sender = sender;
        this.properties = properties;
        this.clock = clock;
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
                tx.inTenant(claim.tenantId(), () -> {
                    outbox.findById(claim.id()).ifPresent(entry -> settle(entry,
                            new SendResult(WhatsAppSender.Outcome.RETRY, "Erro interno ao enviar"), now));
                    return null;
                });
            }
        }
        return claims.size();
    }

    private void process(Claim claim, Instant now) {
        Plan plan = tx.inTenant(claim.tenantId(), () -> {
            OutboxEntry entry = outbox.findById(claim.id()).orElse(null);
            if (entry == null || entry.getStatus() != OutboxStatus.PROCESSING) {
                return null;
            }
            return plan(entry, now);
        });
        if (plan == null) {
            return;
        }
        SendResult result = sender.send(claim.tenantId(), plan.message(), plan.lastAttempt());
        tx.inTenant(claim.tenantId(), () -> {
            outbox.findById(claim.id()).ifPresent(entry -> settle(entry, result, now));
            return null;
        });
    }

    /** Confere se a notificação ainda vale e monta a mensagem; caso contrário, descarta com o motivo. */
    private Plan plan(OutboxEntry entry, Instant now) {
        AppointmentView view = appointments.findInternal(entry.getAppointmentId()).orElse(null);
        SkipReason skip = skipReason(entry, view, now);
        if (skip != null) {
            entry.skip(skip, now);
            return null;
        }
        Appointment a = view.appointment();
        ZoneId zone = view.zone();
        List<String> parameters = List.of(
                param(firstName(view.customer().getName())),
                param(tenants.current().getTradeName()),
                param(a.getServiceName()),
                a.getStartsAt().atZone(zone).format(DATE),
                a.getStartsAt().atZone(zone).format(TIME),
                param(view.barber().getName()));
        OutgoingMessage message = new OutgoingMessage(entry.getId(), entry.getKind().purpose(), a.getCustomerId(),
                a.getId(), view.customer().getPhone(), parameters);
        return new Plan(message, entry.getAttempts() + 1 >= properties.maxAttempts());
    }

    private SkipReason skipReason(OutboxEntry entry, AppointmentView view, Instant now) {
        if (view == null) {
            return SkipReason.NOT_FOUND;
        }
        if (!tenants.current().isActive()) {
            return SkipReason.ACCOUNT_BLOCKED;
        }
        if (!subscriptions.whatsappAllowed()) {
            return SkipReason.PLAN_RESTRICTED;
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
        if (view.customer() == null || !view.customer().isWhatsappOptIn()) {
            return SkipReason.NO_CONSENT;
        }
        return null;
    }

    private void settle(OutboxEntry entry, SendResult result, Instant now) {
        switch (result.outcome()) {
            case ACCEPTED -> entry.sent(now);
            case FAILED -> entry.failed(result.detail(), now);
            case NOT_READY -> entry.waitUntil(now.plus(properties.notReadyDelay()), result.detail());
            case RETRY -> {
                if (entry.getAttempts() + 1 >= properties.maxAttempts()) {
                    entry.failed(result.detail(), now);
                } else {
                    entry.retryAt(now.plus(properties.retryDelay(entry.getAttempts() + 1)), result.detail());
                }
            }
        }
    }

    private static String firstName(String name) {
        String trimmed = name == null ? "" : name.trim();
        int space = trimmed.indexOf(' ');
        return space > 0 ? trimmed.substring(0, space) : trimmed;
    }

    /**
     * A Meta recusa parâmetros com quebra de linha, tabulação ou muitos espaços
     * seguidos: normaliza e limita o tamanho.
     */
    static String param(String value) {
        String clean = value == null ? "" : value.replaceAll("\\s+", " ").trim();
        if (clean.isEmpty()) {
            clean = "-";
        }
        return clean.length() <= 60 ? clean : clean.substring(0, 60);
    }
}
