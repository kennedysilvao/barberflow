package br.com.barberflow.user;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

/**
 * Todas as consultas são filtradas automaticamente pelo tenant atual
 * ({@code @TenantId}); em contexto de sistema, enxergam todos os tenants.
 */
public interface TenantUserRepository extends JpaRepository<TenantUser, UUID> {

    @Query("select tu from TenantUser tu join fetch tu.user order by tu.createdAt")
    List<TenantUser> findAllWithUser();

    @Query("select tu from TenantUser tu join fetch tu.user where tu.id = :id")
    Optional<TenantUser> findWithUserById(UUID id);

    /** Vínculos do usuário em todas as barbearias (uso em contexto de sistema: login). */
    @Query("select tu from TenantUser tu where tu.user.id = :userId order by tu.createdAt")
    List<TenantUser> findAllByUserId(UUID userId);

    /** Vínculo do usuário em um tenant específico (uso em contexto de sistema). */
    @Query("select tu from TenantUser tu join fetch tu.user where tu.id = :membershipId and tu.user.id = :userId")
    Optional<TenantUser> findMembership(UUID membershipId, UUID userId);
}
