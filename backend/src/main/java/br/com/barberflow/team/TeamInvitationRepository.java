package br.com.barberflow.team;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TeamInvitationRepository extends JpaRepository<TeamInvitation, UUID> {

    List<TeamInvitation> findAllByAcceptedAtIsNullOrderByCreatedAtAsc();

    long countByAcceptedAtIsNullAndExpiresAtAfter(java.time.Instant now);

    Optional<TeamInvitation> findByIdAndAcceptedAtIsNull(UUID id);

    Optional<TeamInvitation> findByEmailAndAcceptedAtIsNull(String email);

    /** Uso em contexto de sistema (aceite do convite, antes de existir sessão). */
    Optional<TeamInvitation> findByTokenHash(byte[] tokenHash);
}
