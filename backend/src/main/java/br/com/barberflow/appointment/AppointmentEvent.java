package br.com.barberflow.appointment;

import java.time.Instant;
import java.util.UUID;

/**
 * Publicado (de forma síncrona, na transação da mudança) a cada registro no
 * histórico do agendamento. Outros módulos reagem sem que este dependa deles; por
 * exemplo, as notificações gravam a outbox na mesma transação.
 *
 * @param historyId identificador único do evento (o registro de histórico)
 */
public record AppointmentEvent(UUID appointmentId, UUID historyId, HistoryEvent event,
                               AppointmentStatus fromStatus, AppointmentStatus status,
                               UUID customerId, Instant startsAt, boolean barberChanged) {
}
