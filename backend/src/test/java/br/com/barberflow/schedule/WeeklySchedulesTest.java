package br.com.barberflow.schedule;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import br.com.barberflow.shared.error.ApiException;
import java.time.DayOfWeek;
import java.time.LocalTime;
import java.util.List;
import org.junit.jupiter.api.Test;

class WeeklySchedulesTest {

    private static TimeRange r(String start, String end) {
        return new TimeRange(LocalTime.parse(start), LocalTime.parse(end));
    }

    @Test
    void sortsDaysAndBreaks() {
        List<DaySchedule> result = WeeklySchedules.validate(List.of(
                new DaySchedule(DayOfWeek.FRIDAY, r("09:00", "18:00"), List.of(r("15:00", "15:30"), r("12:00", "13:00"))),
                new DaySchedule(DayOfWeek.MONDAY, r("10:00", "19:00"), List.of())), true);

        assertThat(result).extracting(DaySchedule::weekday).containsExactly(DayOfWeek.MONDAY, DayOfWeek.FRIDAY);
        assertThat(result.get(1).breaks()).containsExactly(r("12:00", "13:00"), r("15:00", "15:30"));
    }

    @Test
    void breaksMayTouchButNotOverlap() {
        WeeklySchedules.validate(List.of(new DaySchedule(DayOfWeek.MONDAY, r("09:00", "18:00"),
                List.of(r("12:00", "12:30"), r("12:30", "13:00")))), true);

        assertThatThrownBy(() -> WeeklySchedules.validate(List.of(new DaySchedule(DayOfWeek.MONDAY,
                r("09:00", "18:00"), List.of(r("12:00", "12:45"), r("12:30", "13:00")))), true))
                .isInstanceOf(ApiException.class).hasMessageContaining("sobrepor");
    }

    @Test
    void rejectsBreakOutsideOrCoveringTheWholeShift() {
        assertThatThrownBy(() -> WeeklySchedules.validate(List.of(new DaySchedule(DayOfWeek.MONDAY,
                r("09:00", "18:00"), List.of(r("08:00", "09:30")))), true)).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> WeeklySchedules.validate(List.of(new DaySchedule(DayOfWeek.MONDAY,
                r("09:00", "18:00"), List.of(r("09:00", "18:00")))), true)).isInstanceOf(ApiException.class);
    }

    @Test
    void rejectsInvalidRangesDuplicatesAndOffGridTimes() {
        assertThatThrownBy(() -> WeeklySchedules.validate(List.of(
                new DaySchedule(DayOfWeek.MONDAY, r("10:00", "10:00"), List.of())), false))
                .hasMessageContaining("depois do início");
        assertThatThrownBy(() -> WeeklySchedules.validate(List.of(
                new DaySchedule(DayOfWeek.MONDAY, r("09:00", "12:00"), List.of()),
                new DaySchedule(DayOfWeek.MONDAY, r("13:00", "18:00"), List.of())), false))
                .hasMessageContaining("apenas uma vez");
        assertThatThrownBy(() -> WeeklySchedules.validate(List.of(
                new DaySchedule(DayOfWeek.MONDAY, r("09:03", "18:00"), List.of())), false))
                .hasMessageContaining("5 minutos");
        assertThatThrownBy(() -> WeeklySchedules.validate(List.of(
                new DaySchedule(DayOfWeek.MONDAY, r("09:00", "18:00"), List.of(r("12:00", "13:00")))), false))
                .hasMessageContaining("não são permitidos");
    }
}
