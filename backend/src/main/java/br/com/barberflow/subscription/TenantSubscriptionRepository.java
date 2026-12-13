package br.com.barberflow.subscription;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

/** Filtrado pelo tenant atual; em contexto de sistema, vê todas as barbearias. */
public interface TenantSubscriptionRepository extends JpaRepository<TenantSubscription, UUID> {

    Optional<TenantSubscription> findFirstBy();

    Optional<TenantSubscription> findByTenantId(UUID tenantId);

    List<TenantSubscription> findAllByTenantIdIn(Collection<UUID> tenantIds);

    long countByPlanId(UUID planId);

    @Query("select s.planId, count(s) from TenantSubscription s group by s.planId")
    List<Object[]> countByPlan();

    @Query("select s.status, count(s) from TenantSubscription s group by s.status")
    List<Object[]> countByStatus();
}
