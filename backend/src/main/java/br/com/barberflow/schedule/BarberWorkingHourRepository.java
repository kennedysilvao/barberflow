package br.com.barberflow.schedule;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface BarberWorkingHourRepository extends JpaRepository<BarberWorkingHour, UUID> {

    List<BarberWorkingHour> findAllByBarberId(UUID barberId);
}
