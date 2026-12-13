package br.com.barberflow.notification;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import jakarta.persistence.LockModeType;
import jakarta.persistence.QueryHint;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.QueryHints;
import org.springframework.data.repository.query.Param;

public interface OutboxRepository extends JpaRepository<OutboxEntry, UUID> {

    boolean existsByDedupKey(String dedupKey);

    Page<OutboxEntry> findAllByOrderByCreatedAtDesc(Pageable pageable);

    Page<OutboxEntry> findAllByStatusInOrderByCreatedAtDesc(Collection<OutboxStatus> statuses, Pageable pageable);

    List<OutboxEntry> findAllByAppointmentIdOrderByCreatedAtAsc(UUID appointmentId);

    /**
     * Somente em contexto de sistema. Reserva notificações vencidas, inclusive as
     * presas em PROCESSING por um processo que caiu (reserva expirada).
     * {@code SKIP LOCKED}: várias instâncias dividem a fila sem enviar duas vezes.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @QueryHints(@QueryHint(name = "jakarta.persistence.lock.timeout", value = "-2"))
    @Query("select o from OutboxEntry o where (o.status = :pending and o.nextAttemptAt <= :now) "
            + "or (o.status = :processing and o.leaseUntil < :now) order by o.nextAttemptAt asc")
    List<OutboxEntry> claimDue(Instant now, OutboxStatus pending, OutboxStatus processing, Pageable pageable);

    /** Retenção (contexto de sistema): itens já processados (enviados, falhos ou descartados). */
    @Modifying
    @Query("delete from OutboxEntry o where o.status in :statuses and o.updatedAt < :cutoff")
    int deleteFinishedBefore(@Param("statuses") Collection<OutboxStatus> statuses,
                             @Param("cutoff") Instant cutoff);
}
