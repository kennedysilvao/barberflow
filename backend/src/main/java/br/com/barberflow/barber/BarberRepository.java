package br.com.barberflow.barber;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/** Consultas filtradas automaticamente pelo tenant atual ({@code @TenantId}). */
public interface BarberRepository extends JpaRepository<Barber, UUID> {

    List<Barber> findAllByOrderByNameAsc();

    List<Barber> findAllByIdIn(Collection<UUID> ids);

    boolean existsByMemberId(UUID memberId);

    boolean existsByMemberIdAndIdNot(UUID memberId, UUID id);
}
