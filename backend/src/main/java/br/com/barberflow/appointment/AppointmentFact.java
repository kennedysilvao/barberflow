package br.com.barberflow.appointment;

import java.time.Instant;
import java.util.UUID;

/**
 * Dados mínimos de um agendamento para indicadores e relatórios.
 * {@code priceCents} é o preço copiado na marcação, não o preço atual do serviço.
 */
public record AppointmentFact(UUID id, Instant startsAt, AppointmentStatus status, AppointmentSource source,
                              Actor cancelledBy, UUID barberId, UUID serviceId, String serviceName,
                              int priceCents, UUID customerId) {}
