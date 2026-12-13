package br.com.barberflow.privacy;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Consultas filtradas automaticamente pelo tenant atual ({@code @TenantId}). */
public interface DataDeletionRequestRepository extends JpaRepository<DataDeletionRequest, UUID> {

    List<DataDeletionRequest> findTop200ByStatusOrderByRequestedAtAsc(DeletionRequestStatus status);

    List<DataDeletionRequest> findTop200ByOrderByRequestedAtDesc();

    Optional<DataDeletionRequest> findByCustomerIdAndStatus(UUID customerId, DeletionRequestStatus status);

    long countByStatus(DeletionRequestStatus status);

    /** Retenção (contexto de sistema): solicitações resolvidas há mais tempo que o prazo. */
    @Modifying
    @Query("delete from DataDeletionRequest r where r.status <> br.com.barberflow.privacy.DeletionRequestStatus.PENDING "
            + "and r.resolvedAt < :cutoff")
    int deleteResolvedBefore(@Param("cutoff") Instant cutoff);
}
