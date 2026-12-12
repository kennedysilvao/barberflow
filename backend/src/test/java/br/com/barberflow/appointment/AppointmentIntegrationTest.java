package br.com.barberflow.appointment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import br.com.barberflow.support.ApiClient;
import br.com.barberflow.support.IntegrationTest;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import tools.jackson.databind.JsonNode;

class AppointmentIntegrationTest extends IntegrationTest {

    @Test
    void staffBooksConfirmedAppointmentWithPriceSnapshot() {
        Shop shop = openShop();
        UUID customer = createCustomer(shop.owner(), "Carlos");
        LocalDate date = futureDate();

        ApiClient.Response res = staffBooking(shop.owner(), customer, shop.serviceId(), shop.barberA(), date, "10:00");
        assertThat(res.status()).as("%s", res.json()).isEqualTo(201);
        JsonNode a = res.json();
        assertThat(a.path("status").asString()).isEqualTo("CONFIRMED");
        assertThat(a.path("source").asString()).isEqualTo("STAFF");
        assertThat(a.path("startsAt").asString()).startsWith(date + "T10:00");
        assertThat(a.path("endsAt").asString()).startsWith(date + "T10:30");
        assertThat(a.path("priceCents").asInt()).isEqualTo(4500);
        assertThat(a.path("customer").path("name").asString()).isEqualTo("Carlos");

        // Gravado em UTC: 10:00 em São Paulo = 13:00 UTC.
        Instant stored = ownerJdbc().queryForObject("select starts_at from appointments where id = ?::uuid",
                Instant.class, a.path("id").asString());
        assertThat(stored).isEqualTo(date.atTime(13, 0).toInstant(java.time.ZoneOffset.UTC));

        // Mudar o preço do serviço não altera o agendamento já marcado.
        shop.owner().put("/api/services/" + shop.serviceId(), Map.of("name", "Corte", "priceCents", 9900,
                "durationMinutes", 30, "barberIds", List.of(shop.barberA(), shop.barberB())));
        JsonNode detail = shop.owner().get("/api/appointments/" + a.path("id").asString()).json();
        assertThat(detail.path("appointment").path("priceCents").asInt()).isEqualTo(4500);
        assertThat(detail.path("history").get(0).path("event").asString()).isEqualTo("CREATED");
    }

    @Test
    void rejectsConflictsAndUnavailableTimes() {
        Shop shop = openShop();
        UUID c1 = createCustomer(shop.owner(), "Um");
        UUID c2 = createCustomer(shop.owner(), "Dois");
        LocalDate date = futureDate();
        assertThat(staffBooking(shop.owner(), c1, shop.serviceId(), shop.barberA(), date, "10:00").status()).isEqualTo(201);

        // Mesmo horário e sobreposição parcial com o mesmo barbeiro.
        assertCode(staffBooking(shop.owner(), c2, shop.serviceId(), shop.barberA(), date, "10:00"), 409, "SLOT_UNAVAILABLE");
        assertCode(staffBooking(shop.owner(), c2, shop.serviceId(), shop.barberA(), date, "10:15"), 409, "SLOT_UNAVAILABLE");
        assertCode(staffBooking(shop.owner(), c2, shop.serviceId(), shop.barberA(), date, "09:45"), 409, "SLOT_UNAVAILABLE");
        // Encostado (termina quando o outro começa) é permitido.
        assertThat(staffBooking(shop.owner(), c2, shop.serviceId(), shop.barberA(), date, "09:30").status()).isEqualTo(201);
        // Fora do funcionamento e terminando depois do fechamento.
        UUID c3 = createCustomer(shop.owner(), "Tres");
        assertCode(staffBooking(shop.owner(), c3, shop.serviceId(), shop.barberA(), date, "08:30"), 409, "SLOT_UNAVAILABLE");
        assertCode(staffBooking(shop.owner(), c3, shop.serviceId(), shop.barberA(), date, "17:45"), 409, "SLOT_UNAVAILABLE");
        // O mesmo cliente não pode estar em dois lugares ao mesmo tempo.
        assertCode(staffBooking(shop.owner(), c1, shop.serviceId(), shop.barberB(), date, "10:00"), 409, "CUSTOMER_OVERLAP");
        // Horário que não é múltiplo de 5 minutos; data no passado.
        assertCode(staffBooking(shop.owner(), c3, shop.serviceId(), shop.barberA(), date, "11:07"), 422, "INVALID_TIME");
        assertCode(staffBooking(shop.owner(), c3, shop.serviceId(), shop.barberA(), LocalDate.now(SAO_PAULO).minusDays(1),
                "11:00"), 422, "TOO_SOON");
    }

    @Test
    void respectsBreaksTimeOffAndBarberServices() {
        Shop shop = openShop();
        UUID customer = createCustomer(shop.owner(), "Cliente");
        LocalDate date = futureDate();
        List<Map<String, Object>> days = java.util.Arrays.stream(java.time.DayOfWeek.values())
                .map(d -> Map.<String, Object>of("weekday", d.name(), "start", "09:00", "end", "18:00",
                        "breaks", List.of(Map.of("start", "12:00", "end", "13:00"))))
                .toList();
        assertThat(shop.owner().put("/api/barbers/" + shop.barberA() + "/schedule", Map.of("days", days)).status()).isEqualTo(200);
        assertCode(staffBooking(shop.owner(), customer, shop.serviceId(), shop.barberA(), date, "12:00"), 409, "SLOT_UNAVAILABLE");
        assertCode(staffBooking(shop.owner(), customer, shop.serviceId(), shop.barberA(), date, "11:45"), 409, "SLOT_UNAVAILABLE");

        Map<String, Object> timeOff = Map.of("startsAt", date + "T14:00", "endsAt", date + "T16:00", "reason", "Médico");
        assertThat(shop.owner().post("/api/barbers/" + shop.barberA() + "/time-off", timeOff).status()).isEqualTo(201);
        assertCode(staffBooking(shop.owner(), customer, shop.serviceId(), shop.barberA(), date, "15:00"), 409, "SLOT_UNAVAILABLE");

        List<String> times = times(shop.owner().get(availability(shop.serviceId(), shop.barberA(), date)));
        assertThat(times).contains("11:30", "13:00", "16:00").doesNotContain("11:45", "12:00", "12:30", "14:00", "15:30");

        // Barbeiro que não faz o serviço.
        UUID other = createService(shop.owner(), "Barba", List.of(shop.barberB()));
        assertCode(staffBooking(shop.owner(), customer, other, shop.barberA(), date, "10:00"), 422, "BARBER_UNAVAILABLE");
        // Barbeiro inativo.
        shop.owner().put("/api/barbers/" + shop.barberB() + "/status", Map.of("status", "INACTIVE"));
        assertCode(staffBooking(shop.owner(), customer, other, shop.barberB(), date, "10:00"), 422, "BARBER_UNAVAILABLE");
    }

    @Test
    void availabilityHidesBookedTimesAndAnyBarberPicksAFreeOne() {
        Shop shop = openShop();
        LocalDate date = futureDate();
        UUID c1 = createCustomer(shop.owner(), "Um");
        UUID c2 = createCustomer(shop.owner(), "Dois");
        UUID c3 = createCustomer(shop.owner(), "Tres");
        staffBooking(shop.owner(), c1, shop.serviceId(), shop.barberA(), date, "10:00");

        assertThat(times(shop.owner().get(availability(shop.serviceId(), shop.barberA(), date))))
                .contains("09:30", "10:30").doesNotContain("09:45", "10:00", "10:15");
        JsonNode any = shop.owner().get(availability(shop.serviceId(), null, date)).json();
        JsonNode ten = slotAt(any, "10:00");
        assertThat(ten.path("barberIds").size()).isEqualTo(1);
        assertThat(ten.path("barberIds").get(0).asString()).isEqualTo(shop.barberB().toString());

        // "Qualquer profissional": só o Bruno está livre às 10:00.
        ApiClient.Response auto = staffBooking(shop.owner(), c2, shop.serviceId(), null, date, "10:00");
        assertThat(auto.status()).isEqualTo(201);
        assertThat(auto.json().path("barber").path("id").asString()).isEqualTo(shop.barberB().toString());
        // Agora ninguém está livre às 10:00.
        assertCode(staffBooking(shop.owner(), c3, shop.serviceId(), null, date, "10:00"), 409, "SLOT_UNAVAILABLE");
    }

    @Test
    void rescheduleMovesTheAppointmentAndFreesTheOldTime() {
        Shop shop = openShop();
        LocalDate date = futureDate();
        UUID c1 = createCustomer(shop.owner(), "Um");
        UUID c2 = createCustomer(shop.owner(), "Dois");
        String id = staffBooking(shop.owner(), c1, shop.serviceId(), shop.barberA(), date, "10:00").json().path("id").asString();
        staffBooking(shop.owner(), c2, shop.serviceId(), shop.barberA(), date, "11:00");

        // Para cima de outro agendamento: recusado.
        assertCode(shop.owner().put("/api/appointments/" + id, change(shop.serviceId(), shop.barberA(), date, "11:00", null)),
                409, "SLOT_UNAVAILABLE");
        // Deslocar 15 min sobrepondo a si mesmo é permitido (o próprio agendamento é ignorado).
        assertThat(shop.owner().put("/api/appointments/" + id,
                change(shop.serviceId(), shop.barberA(), date, "10:15", null)).status()).isEqualTo(200);
        ApiClient.Response moved = shop.owner().put("/api/appointments/" + id,
                change(shop.serviceId(), shop.barberB(), date.plusDays(1), "15:00", "Trocou de dia"));
        assertThat(moved.status()).as("%s", moved.json()).isEqualTo(200);
        assertThat(moved.json().path("barber").path("id").asString()).isEqualTo(shop.barberB().toString());
        assertThat(moved.json().path("notes").asString()).isEqualTo("Trocou de dia");

        assertThat(times(shop.owner().get(availability(shop.serviceId(), shop.barberA(), date)))).contains("10:00", "10:15");
        JsonNode history = shop.owner().get("/api/appointments/" + id).json().path("history");
        assertThat(history.size()).isEqualTo(3);
        assertThat(history.get(2).path("event").asString()).isEqualTo("RESCHEDULED");
        assertThat(history.get(2).path("previousStartsAt").asString()).startsWith(date + "T10:15");
        assertThat(history.get(2).path("previousBarberId").asString()).isEqualTo(shop.barberA().toString());
    }

    @Test
    void statusTransitionsFollowTheLifecycle() {
        Shop shop = openShop();
        LocalDate date = futureDate();
        UUID customer = createCustomer(shop.owner(), "Cliente");
        String id = staffBooking(shop.owner(), customer, shop.serviceId(), shop.barberA(), date, "10:00").json().path("id").asString();

        assertCode(status(shop.owner(), id, "COMPLETED", null), 422, "APPOINTMENT_NOT_STARTED");
        assertCode(status(shop.owner(), id, "PENDING", null), 422, "INVALID_STATUS_TRANSITION");
        ApiClient.Response cancelled = status(shop.owner(), id, "CANCELLED", "Cliente pediu");
        assertThat(cancelled.status()).isEqualTo(200);
        assertThat(cancelled.json().path("cancelledBy").asString()).isEqualTo("STAFF");
        assertCode(status(shop.owner(), id, "CONFIRMED", null), 422, "INVALID_STATUS_TRANSITION");
        assertCode(shop.owner().put("/api/appointments/" + id, change(shop.serviceId(), shop.barberA(), date, "11:00", null)),
                422, "APPOINTMENT_CLOSED");

        // Cancelado libera o horário.
        UUID other = createCustomer(shop.owner(), "Outro");
        assertThat(staffBooking(shop.owner(), other, shop.serviceId(), shop.barberA(), date, "10:00").status()).isEqualTo(201);

        // Atendimento que já começou pode ser concluído.
        UUID past = insertStartedAppointment(shop, customer, shop.barberA());
        ApiClient.Response done = status(shop.owner(), past.toString(), "COMPLETED", null);
        assertThat(done.status()).as("%s", done.json()).isEqualTo(200);
        assertCode(status(shop.owner(), past.toString(), "NO_SHOW", null), 422, "INVALID_STATUS_TRANSITION");
    }

    @Test
    void concurrentRequestsForTheSameSlotBookOnlyOnce() throws Exception {
        Shop shop = openShop();
        LocalDate date = futureDate();
        int attempts = 8;
        List<UUID> customers = new ArrayList<>();
        for (int i = 0; i < attempts; i++) {
            customers.add(createCustomer(shop.owner(), "Cliente " + i));
        }
        ExecutorService pool = Executors.newFixedThreadPool(attempts);
        try {
            List<Callable<Integer>> calls = customers.stream().<Callable<Integer>>map(c -> () ->
                    staffBooking(shop.owner(), c, shop.serviceId(), shop.barberA(), date, "14:00").status()).toList();
            List<Integer> statuses = new ArrayList<>();
            for (Future<Integer> f : pool.invokeAll(calls)) {
                statuses.add(f.get());
            }
            assertThat(statuses).containsOnly(201, 409);
            assertThat(statuses.stream().filter(s -> s == 201).count()).isEqualTo(1);
        } finally {
            pool.shutdownNow();
        }
        Integer stored = ownerJdbc().queryForObject(
                "select count(*) from appointments where barber_id = ? and status <> 'CANCELLED'", Integer.class, shop.barberA());
        assertThat(stored).isEqualTo(1);
    }

    @Test
    void sameIdempotencyKeyCreatesASingleAppointment() {
        Shop shop = openShop();
        UUID customer = createCustomer(shop.owner(), "Cliente");
        Map<String, Object> body = new HashMap<>();
        body.put("customerId", customer);
        body.put("serviceId", shop.serviceId());
        body.put("barberId", shop.barberA());
        body.put("date", futureDate().toString());
        body.put("time", "16:00");
        body.put("idempotencyKey", UUID.randomUUID());
        ApiClient.Response first = shop.owner().post("/api/appointments", body);
        ApiClient.Response second = shop.owner().post("/api/appointments", body);
        assertThat(first.status()).isEqualTo(201);
        assertThat(second.status()).isEqualTo(201);
        assertThat(second.json().path("id").asString()).isEqualTo(first.json().path("id").asString());
    }

    @Test
    void databaseRejectsOverlapEvenWithoutTheApplication() {
        Shop shop = openShop();
        UUID customer = createCustomer(shop.owner(), "Cliente");
        Instant start = Instant.now().plus(10, ChronoUnit.DAYS).truncatedTo(ChronoUnit.HOURS);
        insertAppointment(shop, customer, shop.barberA(), start, "CONFIRMED");
        assertThatThrownBy(() -> insertAppointment(shop, customer, shop.barberA(), start.plus(15, ChronoUnit.MINUTES), "PENDING"))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("appointments_no_overlap");
        // Cancelado não bloqueia; outro barbeiro também não.
        insertAppointment(shop, customer, shop.barberA(), start.plus(15, ChronoUnit.MINUTES), "CANCELLED");
        insertAppointment(shop, customer, shop.barberB(), start, "CONFIRMED");
    }

    @Test
    void barberSeesOnlyOwnAgendaAndRecordsAttendance() {
        Shop shop = openShop();
        String email = unique("barbeiro") + "@teste.com";
        UUID membership = addMember(shop.tenant().tenantId(), email, "BARBER");
        ownerJdbc().update("update barbers set tenant_user_id = ? where id = ?", membership, shop.barberA());
        ApiClient barber = login(email, DEFAULT_PASSWORD);

        LocalDate date = futureDate();
        UUID c1 = createCustomer(shop.owner(), "Do Ana");
        UUID c2 = createCustomer(shop.owner(), "Do Bruno");
        String mine = staffBooking(shop.owner(), c1, shop.serviceId(), shop.barberA(), date, "10:00").json().path("id").asString();
        String theirs = staffBooking(shop.owner(), c2, shop.serviceId(), shop.barberB(), date, "10:00").json().path("id").asString();

        JsonNode list = barber.get("/api/appointments?from=" + date + "&to=" + date).json();
        assertThat(list.size()).isEqualTo(1);
        assertThat(list.get(0).path("id").asString()).isEqualTo(mine);
        assertThat(list.get(0).path("customer").path("phone").asString()).isNotBlank();
        assertThat(barber.get("/api/appointments?from=" + date + "&to=" + date + "&barberId=" + shop.barberB()).json().size()).isZero();
        assertThat(barber.get("/api/appointments/" + theirs).status()).isEqualTo(404);

        assertThat(staffBooking(barber, c1, shop.serviceId(), shop.barberA(), date, "15:00").status()).isEqualTo(403);
        assertThat(barber.get("/api/customers").status()).isEqualTo(403);
        assertThat(barber.get(availability(shop.serviceId(), shop.barberA(), date)).status()).isEqualTo(403);
        assertCode(status(barber, mine, "CANCELLED", null), 403, "FORBIDDEN");

        UUID started = insertStartedAppointment(shop, c1, shop.barberA());
        assertThat(status(barber, started.toString(), "NO_SHOW", null).status()).isEqualTo(200);
        UUID othersStarted = insertStartedAppointment(shop, c2, shop.barberB());
        assertThat(status(barber, othersStarted.toString(), "COMPLETED", null).status()).isEqualTo(404);
    }

    @Test
    void listingIsLimitedToSixWeeksAndCustomerHistoryIsAvailable() {
        Shop shop = openShop();
        LocalDate date = futureDate();
        assertCode(shop.owner().get("/api/appointments?from=" + date + "&to=" + date.plusDays(60)), 422, "INVALID_RANGE");

        UUID customer = createCustomer(shop.owner(), "Fiel");
        staffBooking(shop.owner(), customer, shop.serviceId(), shop.barberA(), date, "10:00");
        staffBooking(shop.owner(), customer, shop.serviceId(), shop.barberA(), date.plusDays(1), "10:00");
        JsonNode history = shop.owner().get("/api/customers/" + customer + "/appointments").json();
        assertThat(history.size()).isEqualTo(2);
        assertThat(history.get(0).path("startsAt").asString()).startsWith(date.plusDays(1).toString());
    }

    // ---------------------------------------------------------------- apoio

    private static String availability(UUID service, UUID barber, LocalDate date) {
        return "/api/appointments/availability?serviceId=" + service + "&date=" + date
                + (barber == null ? "" : "&barberId=" + barber);
    }

    private static List<String> times(ApiClient.Response res) {
        assertThat(res.status()).as("%s", res.json()).isEqualTo(200);
        List<String> times = new ArrayList<>();
        res.json().forEach(s -> times.add(s.path("time").asString().substring(0, 5)));
        return times;
    }

    private static JsonNode slotAt(JsonNode slots, String time) {
        for (JsonNode s : slots) {
            if (s.path("time").asString().startsWith(time)) {
                return s;
            }
        }
        throw new AssertionError("Sem horário " + time);
    }

    private static Map<String, Object> change(UUID service, UUID barber, LocalDate date, String time, String notes) {
        Map<String, Object> body = new HashMap<>();
        body.put("serviceId", service);
        body.put("barberId", barber);
        body.put("date", date.toString());
        body.put("time", time);
        body.put("notes", notes);
        return body;
    }

    private static ApiClient.Response status(ApiClient client, String id, String status, String reason) {
        Map<String, Object> body = new HashMap<>();
        body.put("status", status);
        body.put("reason", reason);
        return client.post("/api/appointments/" + id + "/status", body);
    }

    private static void assertCode(ApiClient.Response res, int status, String code) {
        assertThat(res.status()).as("%s", res.json()).isEqualTo(status);
        assertThat(res.code()).isEqualTo(code);
    }

    /** Agendamento confirmado que começou há 1 hora (inserido direto no banco). */
    private UUID insertStartedAppointment(Shop shop, UUID customer, UUID barber) {
        Instant start = Instant.now().minus(1, ChronoUnit.HOURS).truncatedTo(ChronoUnit.MINUTES);
        return insertAppointment(shop, customer, barber, start, "CONFIRMED");
    }

    private UUID insertAppointment(Shop shop, UUID customer, UUID barber, Instant start, String status) {
        UUID id = UUID.randomUUID();
        boolean cancelled = status.equals("CANCELLED");
        ownerJdbc().update("""
                insert into appointments (id, tenant_id, customer_id, barber_id, service_id, starts_at, ends_at,
                    service_name, price_cents, duration_minutes, status, source, cancelled_by, cancelled_at)
                values (?, ?, ?, ?, ?, ?, ?, 'Corte', 4500, 30, ?, 'STAFF', ?, ?)""",
                id, shop.tenant().tenantId(), customer, barber, shop.serviceId(),
                java.sql.Timestamp.from(start), java.sql.Timestamp.from(start.plus(30, ChronoUnit.MINUTES)), status,
                cancelled ? "STAFF" : null, cancelled ? java.sql.Timestamp.from(Instant.now()) : null);
        return id;
    }
}
