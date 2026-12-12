package br.com.barberflow.schedule;

import java.time.LocalTime;

/** Intervalo de horário local no mesmo dia: [start, end). */
public record TimeRange(LocalTime start, LocalTime end) {

    public boolean contains(TimeRange other) {
        return !other.start.isBefore(start) && !other.end.isAfter(end);
    }

    public boolean overlaps(TimeRange other) {
        return start.isBefore(other.end) && other.start.isBefore(end);
    }
}
