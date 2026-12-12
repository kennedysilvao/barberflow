package br.com.barberflow.schedule;

import br.com.barberflow.shared.error.ApiException;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.time.DayOfWeek;

/**
 * Regras de uma grade semanal (funcionamento da barbearia ou jornada do barbeiro):
 * no máximo uma faixa por dia, horários em múltiplos de 5 minutos e intervalos
 * dentro do expediente, sem sobreposição.
 */
public final class WeeklySchedules {

    public static final int MAX_BREAKS_PER_DAY = 4;
    private static final int GRANULARITY_MINUTES = 5;

    private WeeklySchedules() {}

    /** @return os dias ordenados de segunda a domingo, com intervalos ordenados. */
    public static List<DaySchedule> validate(List<DaySchedule> days, boolean breaksAllowed) {
        EnumSet<DayOfWeek> seen = EnumSet.noneOf(DayOfWeek.class);
        List<DaySchedule> result = new ArrayList<>();
        for (DaySchedule day : days) {
            if (day.weekday() == null || day.hours() == null) {
                throw invalid("Informe o dia da semana e o horário.");
            }
            if (!seen.add(day.weekday())) {
                throw invalid("Cada dia da semana pode aparecer apenas uma vez.");
            }
            checkRange(day.hours());
            if (!breaksAllowed && !day.breaks().isEmpty()) {
                throw invalid("Intervalos não são permitidos aqui.");
            }
            if (day.breaks().size() > MAX_BREAKS_PER_DAY) {
                throw invalid("Use no máximo " + MAX_BREAKS_PER_DAY + " intervalos por dia.");
            }
            List<TimeRange> breaks = new ArrayList<>(day.breaks());
            breaks.sort(Comparator.comparing(TimeRange::start));
            for (int i = 0; i < breaks.size(); i++) {
                TimeRange b = breaks.get(i);
                checkRange(b);
                if (!day.hours().contains(b) || b.equals(day.hours())) {
                    throw invalid("Os intervalos devem ficar dentro do horário de trabalho.");
                }
                if (i > 0 && breaks.get(i - 1).overlaps(b)) {
                    throw invalid("Os intervalos não podem se sobrepor.");
                }
            }
            result.add(new DaySchedule(day.weekday(), day.hours(), breaks));
        }
        result.sort(Comparator.comparing(DaySchedule::weekday));
        return result;
    }

    private static void checkRange(TimeRange range) {
        if (range.start() == null || range.end() == null) {
            throw invalid("Informe o horário de início e de término.");
        }
        if (!onGrid(range.start()) || !onGrid(range.end())) {
            throw invalid("Use horários em múltiplos de 5 minutos.");
        }
        if (!range.start().isBefore(range.end())) {
            throw invalid("O horário de término deve ser depois do início.");
        }
    }

    private static boolean onGrid(LocalTime t) {
        return t.getSecond() == 0 && t.getNano() == 0 && t.getMinute() % GRANULARITY_MINUTES == 0;
    }

    private static ApiException invalid(String message) {
        return ApiException.unprocessable("INVALID_SCHEDULE", message);
    }
}
