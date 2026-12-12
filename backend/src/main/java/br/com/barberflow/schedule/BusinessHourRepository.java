package br.com.barberflow.schedule;

import java.util.List;
import java.util.UUID;
import java.time.DayOfWeek;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface BusinessHourRepository extends JpaRepository<BusinessHour, UUID> {

    List<BusinessHour> findAllByOrderByWeekdayAsc();

    Optional<BusinessHour> findByWeekday(DayOfWeek weekday);
}
