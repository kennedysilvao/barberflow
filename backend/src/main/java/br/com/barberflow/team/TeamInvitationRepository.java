package br.com.barberflow.team;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface TeamInvitationRepository extends JpaRepository<TeamInvitation, UUID> {

    List<TeamInvitation> findAllByAcceptedAtIsNullOrderByCreatedAtAsc();

    long countByAcceptedAtIsNullAndExpiresAtAfter(java.time.Instant now);

    Optional<TeamInvitation> findByIdAndAcceptedAtIsNull(UUID id);

    Optional<TeamInvitation> findByEmailAndAcceptedAtIsNull(String email);

    /** Uso em contexto de sistema (aceite do convite, antes de existir sessão). */
    Optional<TeamInvitation> findByTokenHash(byte[] tokenHash);

    /** Retenção (contexto de sistema): convites vencidos ou já aceitos há mais tempo que o prazo. */
    @Modifying
    @Query("delete from TeamInvitation i where i.expiresAt < :cutoff")
    int deleteExpiredBefore(@Param("cutoff") Instant cutoff);
}
