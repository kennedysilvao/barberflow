package br.com.barberflow.schedule;

import static org.assertj.core.api.Assertions.assertThat;

import br.com.barberflow.support.ApiClient;
import br.com.barberflow.support.IntegrationTest;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ScheduleIntegrationTest extends IntegrationTest {

    private static Map<String, Object> day(String weekday, String start, String end, List<?> breaks) {
        return Map.of("weekday", weekday, "start", start, "end", end, "breaks", breaks);
    }

    private static Map<String, Object> week(List<?> days) {
        return Map.of("days", days);
    }

    private static final Map<String, Object> WEEKDAYS = week(List.of(
            day("MONDAY", "09:00", "19:00", List.of()),
            day("TUESDAY", "09:00", "19:00", List.of()),
            day("SATURDAY", "08:00", "14:00", List.of())));

    @Test
    void replacesBusinessHoursAndReturnsThemOrdered() {
        RegisteredTenant t = registerTenant();
        assertThat(t.owner().get("/api/business-hours").json().path("days").size()).isZero();

        ApiClient.Response saved = t.owner().put("/api/business-hours", week(List.of(
                day("SATURDAY", "08:00", "14:00", List.of()),
                day("MONDAY", "09:00", "19:00", List.of()))));
        assertThat(saved.status()).isEqualTo(200);

        ApiClient.Response read = t.owner().get("/api/business-hours");
        assertThat(read.json().path("days").get(0).path("weekday").asString()).isEqualTo("MONDAY");
        assertThat(read.json().path("days").get(0).path("start").asString()).startsWith("09:00");
        assertThat(read.json().path("days").get(1).path("weekday").asString()).isEqualTo("SATURDAY");

        // Substituição completa: segunda passa a ser fechado.
        t.owner().put("/api/business-hours", week(List.of(day("SATURDAY", "08:00", "12:00", List.of()))));
        assertThat(t.owner().get("/api/business-hours").json().path("days").size()).isEqualTo(1);
    }

    @Test
    void rejectsInvalidBusinessHours() {
        RegisteredTenant t = registerTenant();
        assertInvalid(t.owner().put("/api/business-hours", week(List.of(day("MONDAY", "19:00", "09:00", List.of())))));
        assertInvalid(t.owner().put("/api/business-hours", week(List.of(
                day("MONDAY", "09:00", "12:00", List.of()), day("MONDAY", "13:00", "18:00", List.of())))));
        assertInvalid(t.owner().put("/api/business-hours", week(List.of(day("MONDAY", "09:07", "18:00", List.of())))));
        assertInvalid(t.owner().put("/api/business-hours", week(List.of(day("MONDAY", "09:00", "18:00",
                List.of(Map.of("start", "12:00", "end", "13:00")))))));
    }

    @Test
    void onlyOwnerEditsBusinessHours() {
        RegisteredTenant t = registerTenant();
        String email = unique("gerente") + "@teste.com";
        addMember(t.tenantId(), email, "MANAGER");
        ApiClient manager = login(email, DEFAULT_PASSWORD);

        assertThat(manager.get("/api/business-hours").status()).isEqualTo(200);
        assertThat(manager.put("/api/business-hours", WEEKDAYS).status()).isEqualTo(403);
    }

    @Test
    void newBarberStartsWithTheBusinessHours() {
        RegisteredTenant t = registerTenant();
        t.owner().put("/api/business-hours", WEEKDAYS);
        UUID barber = createBarber(t.owner(), "Novo");

        ApiClient.Response schedule = t.owner().get("/api/barbers/" + barber + "/schedule");
        assertThat(schedule.json().path("days").size()).isEqualTo(3);
        assertThat(schedule.json().path("days").get(2).path("weekday").asString()).isEqualTo("SATURDAY");
        assertThat(schedule.json().path("days").get(2).path("end").asString()).startsWith("14:00");
    }

    @Test
    void barberScheduleKeepsBreaksAndValidatesThem() {
        RegisteredTenant t = registerTenant();
        UUID barber = createBarber(t.owner(), "Com almoço");
        String path = "/api/barbers/" + barber + "/schedule";

        ApiClient.Response saved = t.owner().put(path, week(List.of(
                day("MONDAY", "09:00", "18:00", List.of(Map.of("start", "15:00", "end", "15:15"),
                        Map.of("start", "12:00", "end", "13:00"))),
                day("WEDNESDAY", "10:00", "20:00", List.of()))));
        assertThat(saved.status()).as("%s", saved.json()).isEqualTo(200);

        ApiClient.Response read = t.owner().get(path);
        assertThat(read.json().path("days").size()).isEqualTo(2);
        assertThat(read.json().path("days").get(0).path("breaks").get(0).path("start").asString()).startsWith("12:00");
        assertThat(read.json().path("days").get(0).path("breaks").size()).isEqualTo(2);

        assertInvalid(t.owner().put(path, week(List.of(day("MONDAY", "09:00", "18:00",
                List.of(Map.of("start", "17:30", "end", "18:30")))))));
        assertInvalid(t.owner().put(path, week(List.of(day("MONDAY", "09:00", "18:00",
                List.of(Map.of("start", "12:00", "end", "13:00"), Map.of("start", "12:30", "end", "13:30")))))));
        assertThat(t.owner().get(path).json().path("days").size()).as("grade anterior preservada").isEqualTo(2);
    }

    @Test
    void timeOffIsStoredInTheBarbershopTimezone() {
        RegisteredTenant t = registerTenant();
        UUID barber = createBarber(t.owner(), "De folga");
        String path = "/api/barbers/" + barber + "/time-off";
        LocalDate day = LocalDate.now(ZoneOffset.UTC).plusDays(10);

        ApiClient.Response created = t.owner().post(path, Map.of(
                "startsAt", day + "T00:00", "endsAt", day.plusDays(1) + "T00:00", "reason", "Consulta"));
        assertThat(created.status()).as("%s", created.json()).isEqualTo(201);
        assertThat(created.json().path("startsAt").asString()).startsWith(day + "T00:00");

        // America/Sao_Paulo = UTC-3: meia-noite local é 03:00 UTC.
        Instant stored = ownerJdbc().queryForObject("select starts_at from barber_time_off where barber_id = ?",
                Instant.class, barber);
        assertThat(stored).isEqualTo(day.atTime(3, 0).toInstant(ZoneOffset.UTC));

        assertThat(t.owner().get(path).json().size()).isEqualTo(1);
        String id = created.json().path("id").asString();
        assertThat(t.owner().delete(path + "/" + id).status()).isEqualTo(204);
        assertThat(t.owner().get(path).json().size()).isZero();
    }

    @Test
    void rejectsInvalidTimeOff() {
        RegisteredTenant t = registerTenant();
        UUID barber = createBarber(t.owner(), "Folga inválida");
        String path = "/api/barbers/" + barber + "/time-off";
        LocalDate day = LocalDate.now(ZoneOffset.UTC).plusDays(5);

        ApiClient.Response reversed = t.owner().post(path, Map.of("startsAt", day + "T18:00", "endsAt", day + "T09:00"));
        assertThat(reversed.code()).isEqualTo("INVALID_TIME_OFF");
        ApiClient.Response past = t.owner().post(path, Map.of("startsAt", "2020-01-01T09:00", "endsAt", "2020-01-02T09:00"));
        assertThat(past.code()).isEqualTo("INVALID_TIME_OFF");
    }

    @Test
    void timeOffOfOneBarberCannotBeRemovedThroughAnother() {
        RegisteredTenant t = registerTenant();
        UUID b1 = createBarber(t.owner(), "B1");
        UUID b2 = createBarber(t.owner(), "B2");
        LocalDate day = LocalDate.now(ZoneOffset.UTC).plusDays(3);
        String id = t.owner().post("/api/barbers/" + b1 + "/time-off",
                Map.of("startsAt", day + "T09:00", "endsAt", day + "T12:00")).json().path("id").asString();

        assertThat(t.owner().delete("/api/barbers/" + b2 + "/time-off/" + id).status()).isEqualTo(404);
        assertThat(t.owner().get("/api/barbers/" + b1 + "/time-off").json().size()).isEqualTo(1);
    }

    private static void assertInvalid(ApiClient.Response res) {
        assertThat(res.status()).as("%s", res.json()).isEqualTo(422);
        assertThat(res.code()).isEqualTo("INVALID_SCHEDULE");
    }
}
