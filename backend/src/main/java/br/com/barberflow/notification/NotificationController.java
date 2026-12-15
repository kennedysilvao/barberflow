package br.com.barberflow.notification;

import br.com.barberflow.appointment.AppointmentService.AppointmentView;
import br.com.barberflow.whatsapp.WhatsAppMessage;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Notificações por e-mail: o que enviar, quando, e o histórico de envios. */
@RestController
@RequestMapping("/api/notifications")
@Tag(name = "Notificações")
@PreAuthorize("hasAuthority('NOTIFICATIONS_MANAGE')")
public class NotificationController {

    private static final int MAX_PAGE_SIZE = 100;

    private final NotificationService notifications;

    public NotificationController(NotificationService notifications) {
        this.notifications = notifications;
    }

    @GetMapping("/preferences")
    @Operation(summary = "Mensagens ativas e antecedência dos lembretes")
    public PreferencesDto preferences() {
        return PreferencesDto.of(notifications.preferences());
    }

    @PutMapping("/preferences")
    @Operation(summary = "Altera as mensagens ativas e a antecedência dos lembretes (em horas)")
    public PreferencesDto updatePreferences(@Valid @RequestBody PreferencesDto req) {
        return PreferencesDto.of(notifications.updatePreferences(new NotificationService.PreferencesInput(
                req.confirmation(), req.reschedule(), req.cancellation(), req.firstReminder(),
                req.firstReminderHours(), req.secondReminder(), req.secondReminderHours())));
    }

    @GetMapping
    @Operation(summary = "Histórico de notificações (mais recentes primeiro)")
    public PageResponse history(@RequestParam(required = false) List<OutboxStatus> status,
                                @RequestParam(defaultValue = "0") int page,
                                @RequestParam(defaultValue = "20") int size) {
        Page<NotificationService.HistoryItem> result = notifications.history(status,
                PageRequest.of(Math.max(page, 0), Math.clamp(size, 1, MAX_PAGE_SIZE)));
        return new PageResponse(result.getContent().stream().map(HistoryDto::of).toList(), result.getNumber(),
                result.getSize(), result.getTotalElements());
    }

    public record PreferencesDto(@NotNull Boolean confirmation, @NotNull Boolean reschedule,
                                 @NotNull Boolean cancellation, @NotNull Boolean firstReminder,
                                 @NotNull Integer firstReminderHours, @NotNull Boolean secondReminder,
                                 @NotNull Integer secondReminderHours) {
        static PreferencesDto of(NotificationPreferences p) {
            return new PreferencesDto(p.isConfirmationEnabled(), p.isRescheduleEnabled(), p.isCancellationEnabled(),
                    p.isFirstReminderEnabled(), p.getFirstReminderMinutes() / 60, p.isSecondReminderEnabled(),
                    p.getSecondReminderMinutes() / 60);
        }
    }

    /**
     * Item do histórico. {@code detail} é o motivo de descarte ou o erro.
     * {@code deliveryStatus} só existe em envios antigos pelo WhatsApp (status da Meta:
     * ACCEPTED, SENT, DELIVERED, READ, FAILED); nos e-mails é nulo.
     */
    public record HistoryDto(UUID id, NotificationKind kind, OutboxStatus status, int attempts, String detail,
                             Instant createdAt, Instant processedAt, Instant nextAttemptAt, UUID appointmentId,
                             LocalDateTime appointmentStartsAt, String customerName, String deliveryStatus,
                             Instant deliveryUpdatedAt) {
        static HistoryDto of(NotificationService.HistoryItem item) {
            OutboxEntry e = item.entry();
            AppointmentView view = item.appointment();
            WhatsAppMessage message = item.message();
            return new HistoryDto(e.getId(), e.getKind(), e.getStatus(), e.getAttempts(),
                    message != null && message.getErrorTitle() != null && e.getStatus() != OutboxStatus.SKIPPED
                            ? message.getErrorTitle() : e.getLastError(),
                    e.getCreatedAt(), e.getProcessedAt(),
                    e.getStatus() == OutboxStatus.PENDING ? e.getNextAttemptAt() : null,
                    e.getAppointmentId(),
                    view == null ? null : LocalDateTime.ofInstant(e.getExpectedStartsAt(), view.zone()),
                    view == null || view.customer() == null ? null : view.customer().getName(),
                    message == null ? null : message.getStatus().name(),
                    message == null ? null : message.getStatusUpdatedAt());
        }
    }

    public record PageResponse(List<HistoryDto> items, int page, int size, long total) {}
}
