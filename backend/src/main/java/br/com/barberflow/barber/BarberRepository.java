package br.com.barberflow.barber;

import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Consultas filtradas automaticamente pelo tenant atual ({@code @TenantId}). */
public interface BarberRepository extends JpaRepository<Barber, UUID> {

    List<Barber> findAllByOrderByNameAsc();

    long countByStatus(BarberStatus status);

    /** Somente em contexto de sistema: barbeiros por barbearia e situação. */
    @Query("select b.tenantId, count(b) from Barber b where b.status = :status and b.tenantId in :tenantIds group by b.tenantId")
    List<Object[]> countByTenant(@Param("status") BarberStatus status, @Param("tenantIds") Collection<UUID> tenantIds);

    List<Barber> findAllByIdIn(Collection<UUID> ids);

    boolean existsByMemberId(UUID memberId);

    boolean existsByMemberIdAndIdNot(UUID memberId, UUID id);

    Optional<Barber> findByMemberId(UUID memberId);

    /** SELECT ... FOR UPDATE em ordem de ID (ordem fixa evita deadlock entre reservas). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select b from Barber b where b.id in :ids order by b.id")
    List<Barber> lockAllByIdIn(@Param("ids") Collection<UUID> ids);
}
