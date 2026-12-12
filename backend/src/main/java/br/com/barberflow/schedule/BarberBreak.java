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

/** Intervalo recorrente do barbeiro (ex.: almoço) em um dia da semana. */
@Entity
@Table(name = "barber_breaks")
public class BarberBreak extends TenantScopedEntity {

    @Column(name = "barber_id", nullable = false, updatable = false)
    private UUID barberId;

    @Convert(converter = IsoDayOfWeekConverter.class)
    @Column(nullable = false, updatable = false)
    private DayOfWeek weekday;

    @Column(name = "starts_at", nullable = false)
    private LocalTime startsAt;

    @Column(name = "ends_at", nullable = false)
    private LocalTime endsAt;

    protected BarberBreak() {}

    public BarberBreak(UUID barberId, DayOfWeek weekday, TimeRange range) {
        this.barberId = barberId;
        this.weekday = weekday;
        this.startsAt = range.start();
        this.endsAt = range.end();
    }

    public TimeRange range() {
        return new TimeRange(startsAt, endsAt);
    }

    public UUID getBarberId() { return barberId; }
    public DayOfWeek getWeekday() { return weekday; }
}
