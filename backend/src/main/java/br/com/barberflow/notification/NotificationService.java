package br.com.barberflow.notification;

import br.com.barberflow.appointment.AppointmentService.AppointmentView;
import br.com.barberflow.appointment.AppointmentService;
import br.com.barberflow.audit.AuditService;
import br.com.barberflow.shared.error.ApiException;
import br.com.barberflow.whatsapp.WhatsAppMessage;
import br.com.barberflow.whatsapp.WhatsAppService;
import java.time.Instant;
import java.util.Collection;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Preferências de notificação e histórico de envios da barbearia atual. */
@Service
public class NotificationService {

    /** Notificação com o agendamento e o registro do envio (se houve). */
    public record HistoryItem(OutboxEntry entry, AppointmentView appointment, WhatsAppMessage message) {}

    public record PreferencesInput(boolean confirmation, boolean reschedule, boolean cancellation,
                                   boolean firstReminder, int firstReminderHours, boolean secondReminder,
                                   int secondReminderHours) {}

    private static final int MAX_REMINDER_HOURS = 168;

    private final NotificationPreferencesRepository preferences;
    private final OutboxRepository outbox;
    private final AppointmentService appointments;
    private final WhatsAppService whatsApp;
    private final AuditService audit;

    public NotificationService(NotificationPreferencesRepository preferences, OutboxRepository outbox,
                               AppointmentService appointments, WhatsAppService whatsApp, AuditService audit) {
        this.preferences = preferences;
        this.outbox = outbox;
        this.appointments = appointments;
        this.whatsApp = whatsApp;
        this.audit = audit;
    }

    /** Preferências gravadas ou o padrão (não gravado). */
    @Transactional(readOnly = true)
    public NotificationPreferences preferences() {
        return preferences.findFirstBy().orElseGet(NotificationPreferences::new);
    }

    @Transactional
    public NotificationPreferences updatePreferences(PreferencesInput input) {
        validateHours(input.firstReminderHours());
        validateHours(input.secondReminderHours());
        if (input.firstReminder() && input.secondReminder()
                && input.firstReminderHours() == input.secondReminderHours()) {
            throw ApiException.unprocessable("DUPLICATE_REMINDER", "Os dois lembretes precisam de antecedências diferentes.");
        }
        NotificationPreferences current = preferences.findFirstBy()
                .orElseGet(() -> preferences.save(new NotificationPreferences()));
        current.update(input.confirmation(), input.reschedule(), input.cancellation(), input.firstReminder(),
                input.firstReminderHours() * 60, input.secondReminder(), input.secondReminderHours() * 60);
        audit.record("NOTIFICATION_PREFERENCES_UPDATED", "notification_preferences", current.getId(), null);
        return current;
    }

    private static void validateHours(int hours) {
        if (hours < 1 || hours > MAX_REMINDER_HOURS) {
            throw ApiException.unprocessable("INVALID_REMINDER", "A antecedência do lembrete deve ser de 1 a 168 horas.");
        }
    }

    @Transactional(readOnly = true)
    public Page<HistoryItem> history(Collection<OutboxStatus> statuses, Pageable pageable) {
        Page<OutboxEntry> page = statuses == null || statuses.isEmpty()
                ? outbox.findAllByOrderByCreatedAtDesc(pageable)
                : outbox.findAllByStatusInOrderByCreatedAtDesc(statuses, pageable);
        List<OutboxEntry> entries = page.getContent();
        Map<UUID, AppointmentView> views = appointments.findAllInternal(entries.stream()
                        .map(OutboxEntry::getAppointmentId).collect(Collectors.toSet())).stream()
                .collect(Collectors.toMap(v -> v.appointment().getId(), Function.identity()));
        Map<UUID, WhatsAppMessage> messages = whatsApp.messagesFor(entries.stream().map(OutboxEntry::getId).toList());
        return page.map(e -> new HistoryItem(e, views.get(e.getAppointmentId()), messages.get(e.getId())));
    }

    /** Retenção (contexto de sistema): itens da fila já processados. */
    @Transactional(propagation = Propagation.MANDATORY)
    public int purgeFinishedBefore(Instant cutoff) {
        return outbox.deleteFinishedBefore(EnumSet.of(OutboxStatus.SENT, OutboxStatus.FAILED, OutboxStatus.SKIPPED),
                cutoff);
    }
}
