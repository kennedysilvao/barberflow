package br.com.barberflow.schedule;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.Collection;
import org.springframework.data.jpa.repository.JpaRepository;

public interface BarberTimeOffRepository extends JpaRepository<BarberTimeOff, UUID> {

    List<BarberTimeOff> findAllByBarberIdAndEndsAtAfterOrderByStartsAtAsc(UUID barberId, Instant after);

    Optional<BarberTimeOff> findByIdAndBarberId(UUID id, UUID barberId);

    /** Folgas que tocam o período [from, to). */
    List<BarberTimeOff> findAllByBarberIdInAndStartsAtBeforeAndEndsAtAfter(Collection<UUID> barberIds, Instant to, Instant from);
}
