package br.com.barberflow.schedule;

import java.util.List;
import java.util.UUID;
import java.time.DayOfWeek;
import java.util.Collection;
import org.springframework.data.jpa.repository.JpaRepository;

public interface BarberWorkingHourRepository extends JpaRepository<BarberWorkingHour, UUID> {

    List<BarberWorkingHour> findAllByBarberId(UUID barberId);

    List<BarberWorkingHour> findAllByBarberIdInAndWeekday(Collection<UUID> barberIds, DayOfWeek weekday);
}
