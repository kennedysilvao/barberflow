package br.com.barberflow.appointment;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AppointmentHistoryRepository extends JpaRepository<AppointmentHistory, UUID> {

    List<AppointmentHistory> findAllByAppointmentIdOrderByCreatedAtAsc(UUID appointmentId);

    List<AppointmentHistory> findAllByAppointmentIdIn(Collection<UUID> appointmentIds);
}
