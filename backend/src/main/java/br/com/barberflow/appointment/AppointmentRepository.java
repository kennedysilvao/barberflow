package br.com.barberflow.appointment;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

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

    /** Projeção para indicadores: agendamentos que começam em [from, to), em ordem cronológica. */
    @Query("""
            select new br.com.barberflow.appointment.AppointmentFact(a.id, a.startsAt, a.status, a.source,
                a.cancelledBy, a.barberId, a.serviceId, a.serviceName, a.priceCents, a.customerId)
            from Appointment a
            where a.startsAt >= :from and a.startsAt < :to
            order by a.startsAt asc, a.id asc""")
    List<AppointmentFact> findFacts(@Param("from") Instant from, @Param("to") Instant to);

    long countByStatusInAndStartsAtGreaterThanEqual(Collection<AppointmentStatus> statuses, Instant from);

    /** Somente em contexto de sistema (o hash é único globalmente). */
    Optional<Appointment> findByManageTokenHash(byte[] hash);
}
