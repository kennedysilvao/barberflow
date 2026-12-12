package br.com.barberflow.catalog;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface BarberServiceLinkRepository extends JpaRepository<BarberServiceLink, UUID> {

    List<BarberServiceLink> findAllByServiceId(UUID serviceId);

    List<BarberServiceLink> findAllByBarberId(UUID barberId);
}
