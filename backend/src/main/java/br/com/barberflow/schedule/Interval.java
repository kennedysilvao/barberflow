package br.com.barberflow.schedule;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Período absoluto [start, end). */
public record Interval(Instant start, Instant end) {

    public Interval {
        if (!start.isBefore(end)) {
            throw new IllegalArgumentException("Intervalo vazio ou invertido");
        }
    }

    public boolean overlaps(Interval other) {
        return start.isBefore(other.end) && other.start.isBefore(end);
    }

    public boolean contains(Interval other) {
        return !other.start.isBefore(start) && !other.end.isAfter(end);
    }

    public Duration duration() {
        return Duration.between(start, end);
    }

    /** Remove de {@code base} todos os trechos cobertos por {@code removed}. Resultado ordenado. */
    public static List<Interval> subtract(List<Interval> base, List<Interval> removed) {
        List<Interval> result = new ArrayList<>(base);
        for (Interval cut : removed) {
            List<Interval> next = new ArrayList<>();
            for (Interval piece : result) {
                if (!piece.overlaps(cut)) {
                    next.add(piece);
                    continue;
                }
                if (piece.start.isBefore(cut.start)) {
                    next.add(new Interval(piece.start, cut.start));
                }
                if (cut.end.isBefore(piece.end)) {
                    next.add(new Interval(cut.end, piece.end));
                }
            }
            result = next;
        }
        result.sort(Comparator.comparing(Interval::start));
        return result;
    }
}
