package br.com.barberflow.schedule;

import java.util.List;
import java.util.UUID;
import java.time.DayOfWeek;
import java.util.Collection;
import org.springframework.data.jpa.repository.JpaRepository;

public interface BarberBreakRepository extends JpaRepository<BarberBreak, UUID> {

    List<BarberBreak> findAllByBarberId(UUID barberId);

    List<BarberBreak> findAllByBarberIdInAndWeekday(Collection<UUID> barberIds, DayOfWeek weekday);
}
