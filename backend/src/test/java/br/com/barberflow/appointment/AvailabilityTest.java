package br.com.barberflow.appointment;

import static org.assertj.core.api.Assertions.assertThat;

import br.com.barberflow.appointment.AvailabilityService.Slot;
import br.com.barberflow.schedule.Interval;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class AvailabilityTest {

    private static final ZoneId ZONE = ZoneId.of("America/Sao_Paulo");
    private static final LocalDate DAY = LocalDate.of(2030, 3, 4);
    private static final UUID A = UUID.fromString("00000000-0000-0000-0000-00000000000a");
    private static final UUID B = UUID.fromString("00000000-0000-0000-0000-00000000000b");

    private static Instant at(int hour, int minute) {
        return DAY.atTime(hour, minute).atZone(ZONE).toInstant();
    }

    private static Interval range(int h1, int m1, int h2, int m2) {
        return new Interval(at(h1, m1), at(h2, m2));
    }

    @Test
    void subtractCutsHolesAndKeepsOrder() {
        List<Interval> result = Interval.subtract(List.of(range(9, 0, 18, 0)),
                List.of(range(12, 0, 13, 0), range(8, 0, 9, 30), range(17, 30, 19, 0)));
        assertThat(result).containsExactly(range(9, 30, 12, 0), range(13, 0, 17, 30));
        assertThat(Interval.subtract(List.of(range(9, 0, 10, 0)), List.of(range(9, 0, 10, 0)))).isEmpty();
    }

    @Test
    void slotsFitTheWholeServiceInsideAFreeWindow() {
        Map<UUID, List<Interval>> free = Map.of(A, List.of(range(9, 0, 10, 0), range(11, 0, 11, 45)));
        List<Slot> slots = AvailabilityService.slots(free, DAY, ZONE, 30, 15, Instant.MIN);
        assertThat(slots).extracting(Slot::time).containsExactly(
                LocalTime.of(9, 0), LocalTime.of(9, 15), LocalTime.of(9, 30), LocalTime.of(11, 0), LocalTime.of(11, 15));
    }

    @Test
    void slotsRespectTheEarliestStartAndMergeBarbers() {
        Map<UUID, List<Interval>> free = Map.of(A, List.of(range(9, 0, 11, 0)), B, List.of(range(10, 0, 11, 0)));
        List<Slot> slots = AvailabilityService.slots(free, DAY, ZONE, 60, 30, at(9, 10));
        assertThat(slots).containsExactly(new Slot(LocalTime.of(9, 30), List.of(A)),
                new Slot(LocalTime.of(10, 0), List.of(A, B)));
    }

    @Test
    void statusLifecycle() {
        assertThat(AppointmentStatus.PENDING.canMoveTo(AppointmentStatus.CONFIRMED)).isTrue();
        assertThat(AppointmentStatus.PENDING.canMoveTo(AppointmentStatus.COMPLETED)).isFalse();
        assertThat(AppointmentStatus.CONFIRMED.canMoveTo(AppointmentStatus.NO_SHOW)).isTrue();
        assertThat(AppointmentStatus.CANCELLED.canMoveTo(AppointmentStatus.CONFIRMED)).isFalse();
        assertThat(AppointmentStatus.OCCUPYING).doesNotContain(AppointmentStatus.CANCELLED, AppointmentStatus.NO_SHOW);
    }
}
