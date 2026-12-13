package br.com.barberflow.appointment;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/** Consultas filtradas automaticamente pelo tenant atual ({@code @TenantId}). */
public interface AppointmentRepository extends JpaRepository<Appointment, UUID> {

    /** Agendamentos dos barbeiros que tocam o período [from, to). */
    List<Appointment> findAllByBarberIdInAndStatusInAndStartsAtBeforeAndEndsAtAfter(
            Collection<UUID> barberIds, Collection<AppointmentStatus> statuses, Instant to, Instant from);

    List<Appointment> findAllByStartsAtGreaterThanEqualAndStartsAtLessThanOrderByStartsAtAsc(Instant from, Instant to);

    List<Appointment> findAllByBarberIdAndStartsAtGreaterThanEqualAndStartsAtLessThanOrderByStartsAtAsc(
            UUID barberId, Instant from, Instant to);

    List<Appointment> findTop200ByCustomerIdOrderByStartsAtDesc(UUID customerId);

    Optional<Appointment> findByIdempotencyKey(UUID idempotencyKey);

    List<Appointment> findAllByCustomerIdAndStatusInAndStartsAtBeforeAndEndsAtAfter(
            UUID customerId, Collection<AppointmentStatus> statuses, Instant to, Instant from);

    long countByCustomerIdAndSourceAndStatusInAndStartsAtAfter(
            UUID customerId, AppointmentSource source, Collection<AppointmentStatus> statuses, Instant after);

    List<Appointment> findAllByStatusAndStartsAtGreaterThanEqualAndStartsAtLessThan(
            AppointmentStatus status, Instant from, Instant to);

    /** Somente em contexto de sistema (o hash é único globalmente). */
    Optional<Appointment> findByManageTokenHash(byte[] hash);
}
