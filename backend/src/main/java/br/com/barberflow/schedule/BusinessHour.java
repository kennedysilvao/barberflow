package br.com.barberflow.schedule;

import br.com.barberflow.shared.persistence.IsoDayOfWeekConverter;
import br.com.barberflow.shared.persistence.TenantScopedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.DayOfWeek;
import java.time.LocalTime;

/** Horário de funcionamento da barbearia em um dia da semana (hora local). */
@Entity
@Table(name = "business_hours")
public class BusinessHour extends TenantScopedEntity {

    @Convert(converter = IsoDayOfWeekConverter.class)
    @Column(nullable = false, updatable = false)
    private DayOfWeek weekday;

    @Column(name = "opens_at", nullable = false)
    private LocalTime opensAt;

    @Column(name = "closes_at", nullable = false)
    private LocalTime closesAt;

    protected BusinessHour() {}

    public BusinessHour(DayOfWeek weekday, TimeRange hours) {
        this.weekday = weekday;
        this.opensAt = hours.start();
        this.closesAt = hours.end();
    }

    public TimeRange hours() {
        return new TimeRange(opensAt, closesAt);
    }

    public DayOfWeek getWeekday() { return weekday; }
}
