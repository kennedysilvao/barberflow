package br.com.barberflow.customer;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

/** Consultas filtradas automaticamente pelo tenant atual ({@code @TenantId}). */
public interface CustomerRepository extends JpaRepository<Customer, UUID> {

    Page<Customer> findAllByOrderByNameAsc(Pageable pageable);

    Page<Customer> findByNameContainingIgnoreCaseOrderByNameAsc(String name, Pageable pageable);

    Page<Customer> findByPhoneContainingOrderByNameAsc(String digits, Pageable pageable);

    Optional<Customer> findByEmail(String email);

    boolean existsByEmailAndIdNot(String email, UUID id);

    List<Customer> findAllByIdIn(Collection<UUID> ids);
}
