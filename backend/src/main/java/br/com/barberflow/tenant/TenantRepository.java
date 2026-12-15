package br.com.barberflow.tenant;

import java.time.Instant;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Limit;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TenantRepository extends JpaRepository<Tenant, UUID> {

    boolean existsBySlug(String slug);

    Optional<Tenant> findBySlug(String slug);

    /** Somente em contexto de sistema. */
    List<Tenant> findAllByOrderByCreatedAtDesc(Limit limit);

    /** Busca da plataforma por nome, endereço ou e-mail ({@code pattern} já em minúsculas, com %). */
    @Query("""
            select t from Tenant t
            where (:status is null or t.status = :status)
              and (lower(t.tradeName) like :pattern or t.slug like :pattern or lower(coalesce(t.email, '')) like :pattern)""")
    Page<Tenant> adminSearch(@Param("status") TenantStatus status, @Param("pattern") String pattern, Pageable pageable);

    long countByStatus(TenantStatus status);

    /** Somente em contexto de sistema. */
    @Query("select t.id from Tenant t where t.status = :status")
    List<UUID> findIdsByStatus(@Param("status") TenantStatus status);

    long countByCreatedAtGreaterThanEqual(Instant since);

    /** Somente em contexto de sistema. */
    List<Tenant> findAllByTradeNameContainingIgnoreCaseOrSlugContainingOrderByTradeNameAsc(
            String name, String slug, Limit limit);
}
