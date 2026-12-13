package br.com.barberflow.subscription;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SubscriptionPlanRepository extends JpaRepository<SubscriptionPlan, UUID> {

    List<SubscriptionPlan> findAllByOrderByActiveDescNameAsc();

    Optional<SubscriptionPlan> findByDefaultPlanTrue();

    boolean existsByCode(String code);
}
