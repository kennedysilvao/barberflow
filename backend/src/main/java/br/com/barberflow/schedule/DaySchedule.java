package br.com.barberflow.schedule;

import java.time.DayOfWeek;
import java.util.List;

/** Horário de um dia da semana: expediente e intervalos (ex.: almoço). */
public record DaySchedule(DayOfWeek weekday, TimeRange hours, List<TimeRange> breaks) {

    public DaySchedule {
        breaks = breaks == null ? List.of() : List.copyOf(breaks);
    }
}
