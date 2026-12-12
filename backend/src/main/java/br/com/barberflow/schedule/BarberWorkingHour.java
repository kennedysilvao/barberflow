package br.com.barberflow.schedule;

import br.com.barberflow.shared.persistence.IsoDayOfWeekConverter;
import br.com.barberflow.shared.persistence.TenantScopedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.DayOfWeek;
import java.time.LocalTime;
import java.util.UUID;

/** Jornada do barbeiro em um dia da semana (hora local da barbearia). */
@Entity
@Table(name = "barber_working_hours")
public class BarberWorkingHour extends TenantScopedEntity {

    @Column(name = "barber_id", nullable = false, updatable = false)
    private UUID barberId;

    @Convert(converter = IsoDayOfWeekConverter.class)
    @Column(nullable = false, updatable = false)
    private DayOfWeek weekday;

    @Column(name = "starts_at", nullable = false)
    private LocalTime startsAt;

    @Column(name = "ends_at", nullable = false)
    private LocalTime endsAt;

    protected BarberWorkingHour() {}

    public BarberWorkingHour(UUID barberId, DayOfWeek weekday, TimeRange hours) {
        this.barberId = barberId;
        this.weekday = weekday;
        this.startsAt = hours.start();
        this.endsAt = hours.end();
    }

    public TimeRange hours() {
        return new TimeRange(startsAt, endsAt);
    }

    public UUID getBarberId() { return barberId; }
    public DayOfWeek getWeekday() { return weekday; }
}
