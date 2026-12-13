package br.com.barberflow.notification;

import br.com.barberflow.appointment.Appointment;
import br.com.barberflow.appointment.AppointmentEvent;
import br.com.barberflow.appointment.AppointmentService;
import br.com.barberflow.appointment.AppointmentStatus;
import br.com.barberflow.customer.Customer;
import br.com.barberflow.customer.CustomerService;
import br.com.barberflow.subscription.SubscriptionService;
import br.com.barberflow.tenant.TenantService;
import br.com.barberflow.whatsapp.WhatsAppService;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Decide quais notificações criar e as grava na outbox.
 *
 * <ul>
 *   <li>Confirmação, remarcação e cancelamento: reagem ao {@link AppointmentEvent},
 *       na MESMA transação da mudança. Se o agendamento não for gravado, a
 *       notificação também não é; se for, ela não se perde.</li>
 *   <li>Lembretes: {@link #planReminders} roda periodicamente e cria o lembrete
 *       quando chega a hora, sempre com o horário ATUAL do agendamento. A chave
 *       inclui o horário: remarcar gera um lembrete novo, e o antigo nunca existe.</li>
 * </ul>
 * Só entra na fila se a barbearia tem WhatsApp validado, a mensagem está ativa e o
 * cliente autorizou. Tudo é conferido de novo no momento do envio.
 */
@Component
public class NotificationPlanner {

    private final OutboxRepository outbox;
    private final NotificationService notifications;
    private final WhatsAppService whatsApp;
    private final CustomerService customers;
    private final AppointmentService appointments;
    private final NotificationProperties properties;
    private final Clock clock;
    private final SubscriptionService subscriptions;
    private final TenantService tenants;

    public NotificationPlanner(OutboxRepository outbox, NotificationService notifications, WhatsAppService whatsApp,
                               CustomerService customers, AppointmentService appointments,
                               NotificationProperties properties, Clock clock,
                SubscriptionService subscriptions, TenantService tenants) {
        this.subscriptions = subscriptions;
        this.tenants = tenants;
        this.outbox = outbox;
        this.notifications = notifications;
        this.whatsApp = whatsApp;
        this.customers = customers;
        this.appointments = appointments;
        this.properties = properties;
        this.clock = clock;
    }

    @EventListener
    @Transactional(propagation = Propagation.MANDATORY)
    public void onAppointmentEvent(AppointmentEvent event) {
        NotificationKind kind = kindFor(event);
        Instant now = clock.instant();
        if (kind == null || !event.startsAt().isAfter(now) || !whatsApp.acceptsNotifications()
                || !subscriptions.whatsappAllowed() || !notifications.preferences().enabled(kind)
                || !customers.require(event.customerId()).isWhatsappOptIn()) {
            return;
        }
        String key = kind.name() + ":" + event.historyId();
        if (!outbox.existsByDedupKey(key)) {
            outbox.save(new OutboxEntry(event.appointmentId(), kind, key, event.startsAt(), now));
        }
    }

    static NotificationKind kindFor(AppointmentEvent event) {
        AppointmentStatus status = event.status();
        return switch (event.event()) {
            case CREATED -> status == AppointmentStatus.CONFIRMED ? NotificationKind.CONFIRMATION : null;
            case STATUS_CHANGED -> status == AppointmentStatus.CONFIRMED ? NotificationKind.CONFIRMATION
                    : status == AppointmentStatus.CANCELLED ? NotificationKind.CANCELLATION : null;
            case RESCHEDULED -> status.isOpen() ? NotificationKind.RESCHEDULE : null;
            case UPDATED -> null;
        };
    }

    /**
     * Cria os lembretes que venceram até {@code now} na barbearia atual.
     * Um lembrete vence em {@code início − antecedência}; é criado se esse momento
     * caiu na janela de tolerância e se o horário já estava marcado nesse momento
     * (quem marca com 3 h de antecedência não recebe o lembrete de 24 h).
     *
     * @return quantos lembretes foram criados
     */
    @Transactional
    public int planReminders(Instant now) {
        NotificationPreferences preferences = notifications.preferences();
        if (!preferences.enabled(NotificationKind.REMINDER) || !whatsApp.acceptsNotifications()
                || !subscriptions.whatsappAllowed() || !tenants.current().isActive()) {
            return 0;
        }
        int created = 0;
        for (int minutes : preferences.reminderOffsets()) {
            Duration offset = Duration.ofMinutes(minutes);
            Duration lateness = min(properties.reminderLateness(), offset.dividedBy(2));
            List<Appointment> due = appointments.confirmedStartingBetween(now.plus(offset).minus(lateness),
                    now.plus(offset).plusSeconds(1));
            if (due.isEmpty()) {
                continue;
            }
            Map<UUID, Customer> byId = customers.byIds(due.stream().map(Appointment::getCustomerId)
                    .collect(Collectors.toSet()));
            for (Appointment appointment : due) {
                Instant dueAt = appointment.getStartsAt().minus(offset);
                Customer customer = byId.get(appointment.getCustomerId());
                if (dueAt.isAfter(now) || appointment.getScheduleChangedAt().isAfter(dueAt)
                        || customer == null || !customer.isWhatsappOptIn()) {
                    continue;
                }
                String key = "REMINDER:" + minutes + ":" + appointment.getId() + ":"
                        + appointment.getStartsAt().getEpochSecond();
                if (!outbox.existsByDedupKey(key)) {
                    outbox.save(new OutboxEntry(appointment.getId(), NotificationKind.REMINDER, key,
                            appointment.getStartsAt(), now));
                    created++;
                }
            }
        }
        return created;
    }

    private static Duration min(Duration a, Duration b) {
        return a.compareTo(b) <= 0 ? a : b;
    }
}
