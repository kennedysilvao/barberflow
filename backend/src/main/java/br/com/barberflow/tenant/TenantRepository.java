package br.com.barberflow.tenant;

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

    /** Somente em contexto de sistema. */
    List<Tenant> findAllByTradeNameContainingIgnoreCaseOrSlugContainingOrderByTradeNameAsc(
            String name, String slug, Limit limit);
}
