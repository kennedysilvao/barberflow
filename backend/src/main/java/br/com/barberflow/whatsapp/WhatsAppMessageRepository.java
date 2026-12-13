package br.com.barberflow.whatsapp;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface WhatsAppMessageRepository extends JpaRepository<WhatsAppMessage, UUID> {

    Optional<WhatsAppMessage> findByReferenceId(UUID referenceId);

    List<WhatsAppMessage> findAllByReferenceIdIn(Collection<UUID> referenceIds);

    Optional<WhatsAppMessage> findByWamid(String wamid);

    Page<WhatsAppMessage> findAllByStatusInAndCreatedAtAfterOrderByCreatedAtDesc(
            Collection<MessageStatus> statuses, Instant after, Pageable pageable);

    /** Somente em contexto de sistema: falhas por barbearia (painel da plataforma). */
    @Query("select m.tenantId, count(m) from WhatsAppMessage m "
            + "where m.status in :statuses and m.createdAt >= :since and m.tenantId in :tenantIds group by m.tenantId")
    List<Object[]> countByTenant(Collection<MessageStatus> statuses, Instant since, Collection<UUID> tenantIds);

    long countByStatusInAndCreatedAtGreaterThanEqual(Collection<MessageStatus> statuses, Instant since);

    /** Retenção (contexto de sistema). */
    @Modifying
    @Query("delete from WhatsAppMessage m where m.createdAt < :cutoff")
    int deleteOlderThan(@Param("cutoff") Instant cutoff);
}
