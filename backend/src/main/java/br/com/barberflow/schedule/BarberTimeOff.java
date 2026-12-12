package br.com.barberflow.schedule;

import br.com.barberflow.shared.persistence.TenantScopedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/** Folga, férias ou ausência pontual do barbeiro: período em que não atende. */
@Entity
@Table(name = "barber_time_off")
public class BarberTimeOff extends TenantScopedEntity {

    @Column(name = "barber_id", nullable = false, updatable = false)
    private UUID barberId;

    @Column(name = "starts_at", nullable = false)
    private Instant startsAt;

    @Column(name = "ends_at", nullable = false)
    private Instant endsAt;

    @Column(length = 120)
    private String reason;

    protected BarberTimeOff() {}

    public BarberTimeOff(UUID barberId, Instant startsAt, Instant endsAt, String reason) {
        this.barberId = barberId;
        this.startsAt = startsAt;
        this.endsAt = endsAt;
        this.reason = reason;
    }

    public UUID getBarberId() { return barberId; }
    public Instant getStartsAt() { return startsAt; }
    public Instant getEndsAt() { return endsAt; }
    public String getReason() { return reason; }
}
