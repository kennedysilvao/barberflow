package br.com.barberflow.booking;

import static org.assertj.core.api.Assertions.assertThat;

import br.com.barberflow.support.ApiClient;
import br.com.barberflow.support.IntegrationTest;
import br.com.barberflow.support.Settings;
import br.com.barberflow.support.TestImages;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

class PublicBookingIntegrationTest extends IntegrationTest {

    @Test
    void publicPageShowsOnlyBookableData() {
        Shop shop = openShop();
        UUID inactiveService = createService(shop.owner(), "Antigo", List.of(shop.barberA()));
        shop.owner().put("/api/services/" + inactiveService + "/status", Map.of("status", "INACTIVE"));
        UUID lonely = createBarber(shop.owner(), "Sem serviço");

        ApiClient visitor = newClient();
        ApiClient.Response res = visitor.get("/api/public/barbershops/" + shop.slug());
        assertThat(res.status()).as("%s", res.json()).isEqualTo(200);
        JsonNode page = res.json();
        assertThat(page.path("name").asString()).isEqualTo("Barbearia " + shop.slug());
        assertThat(page.path("businessHours").size()).isEqualTo(7);
        assertThat(page.path("services").size()).isEqualTo(1);
        assertThat(page.path("services").get(0).path("barberIds").size()).isEqualTo(2);
        assertThat(page.path("barbers").size()).isEqualTo(2);
        assertThat(page.toString()).doesNotContain(lonely.toString(), inactiveService.toString(), "5511988887777",
                shop.tenant().tenantId().toString());
        assertThat(page.path("barbers").get(0).has("phone")).isFalse();

        assertThat(visitor.get("/api/public/barbershops/nao-existe-mesmo").status()).isEqualTo(404);
        ownerJdbc().update("update tenants set status = 'BLOCKED' where id = ?", shop.tenant().tenantId());
        assertThat(visitor.get("/api/public/barbershops/" + shop.slug()).status()).isEqualTo(404);
    }

    @Test
    void customerBooksWithoutAccountAndEmailIsRecorded() {
        Shop shop = openShop();
        ApiClient visitor = newClient();
        LocalDate date = futureDate();
        List<String> times = times(visitor, shop.slug(), shop.serviceId(), null, date);
        assertThat(times).contains("09:00", "17:30").doesNotContain("17:45");

        ApiClient.Response booked = visitor.post(bookingPath(shop.slug()),
                booking(shop.serviceId(), null, date, "10:00", "Pedro Cliente", "(11) 91234-5678", "Pedro@Teste.com"));
        assertThat(booked.status()).as("%s", booked.json()).isEqualTo(201);
        JsonNode body = booked.json();
        assertThat(body.path("manageToken").asString()).hasSizeGreaterThan(30);
        assertThat(body.path("booking").path("status").asString()).isEqualTo("CONFIRMED");
        assertThat(body.path("booking").path("startsAt").asString()).startsWith(date + "T10:00");
        assertThat(body.path("booking").path("canCancel").asBoolean()).isTrue();

        Map<String, Object> customer = ownerJdbc().queryForMap(
                "select name, email from customers where tenant_id = ? and phone = ?",
                shop.tenant().tenantId(), "5511912345678");
        assertThat(customer.get("email")).isEqualTo("pedro@teste.com");
        Map<String, Object> appointment = ownerJdbc().queryForMap(
                "select source, created_by, manage_token_hash from appointments where tenant_id = ?",
                shop.tenant().tenantId());
        assertThat(appointment.get("source")).isEqualTo("ONLINE");
        assertThat(appointment.get("created_by")).isNull();
        assertThat(new String((byte[]) appointment.get("manage_token_hash"))).doesNotContain(body.path("manageToken").asString());

        // O horário marcado some da lista para quem escolheu "qualquer profissional" só se todos estiverem ocupados.
        assertThat(times(visitor, shop.slug(), shop.serviceId(), null, date)).contains("10:00");
        JsonNode staffView = shop.owner().get("/api/appointments?from=" + date + "&to=" + date).json();
        String chosen = staffView.get(0).path("barber").path("id").asString();
        assertThat(times(visitor, shop.slug(), shop.serviceId(), UUID.fromString(chosen), date)).doesNotContain("10:00");

        // Mesmo e-mail (com outra grafia e outro telefone): reaproveita o cadastro sem trocar
        // o nome nem o telefone.
        ApiClient.Response again = visitor.post(bookingPath(shop.slug()),
                booking(shop.serviceId(), null, date, "15:00", "Outro Nome", "(21) 98888-7777", "PEDRO@Teste.com"));
        assertThat(again.status()).as("%s", again.json()).isEqualTo(201);
        assertThat(again.json().path("booking").path("customerName").asString()).isEqualTo("Pedro Cliente");
        assertThat(ownerJdbc().queryForMap("select count(*) as n, max(phone) as phone from customers where tenant_id = ?",
                shop.tenant().tenantId())).containsEntry("n", 1L).containsEntry("phone", "5511912345678");

        // Mesmo telefone com outro e-mail: é outro cliente (o telefone serve só para contato).
        ApiClient.Response family = visitor.post(bookingPath(shop.slug()),
                booking(shop.serviceId(), null, date, "16:00", "Filha do Pedro", "11912345678", "filha@teste.com"));
        assertThat(family.status()).as("%s", family.json()).isEqualTo(201);
        assertThat(family.json().path("booking").path("customerName").asString()).isEqualTo("Filha do Pedro");
        assertThat(ownerJdbc().queryForObject("select count(*) from customers where tenant_id = ? and phone = ?",
                Integer.class, shop.tenant().tenantId(), "5511912345678")).isEqualTo(2);

        // E-mail obrigatório e válido.
        Map<String, Object> noEmail = booking(shop.serviceId(), null, date, "16:00", "Sem E-mail", uniquePhone(), null);
        assertCode(visitor.post(bookingPath(shop.slug()), noEmail), 400, "VALIDATION_ERROR");
        Map<String, Object> badEmail = booking(shop.serviceId(), null, date, "16:00", "E-mail Ruim", uniquePhone(), "nao-e-email");
        assertCode(visitor.post(bookingPath(shop.slug()), badEmail), 400, "VALIDATION_ERROR");
    }

    @Test
    void onlineRulesApply() {
        Shop shop = openShop();
        Map<String, Object> settings = Settings.body(true);
        settings.put("autoConfirmAppointments", false);
        settings.put("maxDaysAhead", 5);
        settings.put("minAdvanceMinutes", 24 * 60);
        assertThat(shop.owner().put("/api/tenant/settings", settings).status()).isEqualTo(200);
        ApiClient visitor = newClient();
        LocalDate today = LocalDate.now(SAO_PAULO);

        assertThat(times(visitor, shop.slug(), shop.serviceId(), null, today)).isEmpty();
        assertThat(times(visitor, shop.slug(), shop.serviceId(), null, today.plusDays(6))).isEmpty();
        assertCode(visitor.post(bookingPath(shop.slug()), booking(shop.serviceId(), null, today, "17:00", "A", uniquePhone(), anyEmail())),
                422, "TOO_SOON");
        assertCode(visitor.post(bookingPath(shop.slug()), booking(shop.serviceId(), null, today.plusDays(6), "10:00", "A",
                uniquePhone(), anyEmail())), 422, "TOO_FAR");
        // Fora da grade de 15 minutos (o painel permite; a página pública não).
        assertCode(visitor.post(bookingPath(shop.slug()), booking(shop.serviceId(), null, today.plusDays(3), "10:05", "A",
                uniquePhone(), anyEmail())), 422, "INVALID_TIME");

        ApiClient.Response pending = visitor.post(bookingPath(shop.slug()),
                booking(shop.serviceId(), shop.barberA(), today.plusDays(3), "10:00", "A", uniquePhone(), anyEmail()));
        assertThat(pending.status()).isEqualTo(201);
        assertThat(pending.json().path("booking").path("status").asString()).isEqualTo("PENDING");
        // Pendente também ocupa a agenda.
        assertCode(visitor.post(bookingPath(shop.slug()), booking(shop.serviceId(), shop.barberA(), today.plusDays(3),
                "10:00", "B", uniquePhone(), anyEmail())), 409, "SLOT_UNAVAILABLE");
    }

    @Test
    void customerManagesTheBookingThroughTheLink() {
        Shop shop = openShop();
        ApiClient visitor = newClient();
        LocalDate date = futureDate();
        String token = visitor.post(bookingPath(shop.slug()),
                booking(shop.serviceId(), shop.barberA(), date, "11:00", "Ana Cliente", uniquePhone(), anyEmail()))
                .json().path("manageToken").asString();

        ApiClient other = newClient();
        JsonNode found = other.post("/api/public/appointments/lookup", Map.of("token", token)).json();
        assertThat(found.path("serviceName").asString()).isEqualTo("Corte");
        assertThat(found.path("barberName").asString()).isEqualTo("Ana");
        assertThat(other.post("/api/public/appointments/lookup", Map.of("token", token + "x")).status()).isEqualTo(404);

        ApiClient.Response cancelled = other.post("/api/public/appointments/cancel", Map.of("token", token, "reason", "Imprevisto"));
        assertThat(cancelled.status()).as("%s", cancelled.json()).isEqualTo(200);
        assertThat(cancelled.json().path("status").asString()).isEqualTo("CANCELLED");
        assertThat(cancelled.json().path("canCancel").asBoolean()).isFalse();
        assertCode(other.post("/api/public/appointments/cancel", Map.of("token", token)), 422, "APPOINTMENT_CLOSED");
        String cancelledBy = ownerJdbc().queryForObject("select cancelled_by from appointments where tenant_id = ?",
                String.class, shop.tenant().tenantId());
        assertThat(cancelledBy).isEqualTo("CUSTOMER");
        assertThat(times(visitor, shop.slug(), shop.serviceId(), shop.barberA(), date)).contains("11:00");
    }

    @Test
    void cancellationWindowIsEnforced() {
        Shop shop = openShop();
        Map<String, Object> settings = Settings.body(true);
        settings.put("cancellationMinHours", 168);
        shop.owner().put("/api/tenant/settings", settings);
        String token = newClient().post(bookingPath(shop.slug()),
                booking(shop.serviceId(), null, futureDate(), "11:00", "Ana", uniquePhone(), anyEmail()))
                .json().path("manageToken").asString();
        ApiClient other = newClient();
        assertThat(other.post("/api/public/appointments/lookup", Map.of("token", token)).json().path("canCancel").asBoolean())
                .isFalse();
        assertCode(other.post("/api/public/appointments/cancel", Map.of("token", token)), 422, "CANCELLATION_WINDOW_CLOSED");
    }

    @Test
    void repeatedRequestIdDoesNotDuplicateAndLimitsApply() {
        Shop shop = openShop();
        ApiClient visitor = newClient();
        LocalDate date = futureDate();
        String email = anyEmail();
        Map<String, Object> body = booking(shop.serviceId(), null, date, "09:00", "Repetido", uniquePhone(), email);
        assertThat(visitor.post(bookingPath(shop.slug()), body).status()).isEqualTo(201);
        assertThat(visitor.post(bookingPath(shop.slug()), body).status()).isEqualTo(201);
        Integer count = ownerJdbc().queryForObject("select count(*) from appointments where tenant_id = ?", Integer.class,
                shop.tenant().tenantId());
        assertThat(count).isEqualTo(1);

        // Até 3 agendamentos futuros em aberto por cliente (e-mail) na página pública, mesmo com outro telefone.
        assertThat(visitor.post(bookingPath(shop.slug()), booking(shop.serviceId(), null, date, "11:00", "R", uniquePhone(), email))
                .status()).isEqualTo(201);
        assertThat(visitor.post(bookingPath(shop.slug()), booking(shop.serviceId(), null, date, "13:00", "R", uniquePhone(), email))
                .status()).isEqualTo(201);
        assertCode(visitor.post(bookingPath(shop.slug()), booking(shop.serviceId(), null, date, "15:00", "R", uniquePhone(), email)),
                422, "TOO_MANY_BOOKINGS");
        // Limite por e-mail (5 tentativas/hora, contando as recusadas).
        assertThat(visitor.post(bookingPath(shop.slug()), booking(shop.serviceId(), null, date, "16:00", "R", uniquePhone(), email))
                .status()).isEqualTo(429);
    }

    @Test
    void onlyLogoAndActiveBarberPhotosArePublic() {
        Shop shop = openShop();
        shop.owner().putFile("/api/tenant/logo", "logo.png", "image/png", TestImages.png(64, 64, false));
        shop.owner().putFile("/api/barbers/" + shop.barberA() + "/photo", "a.png", "image/png", TestImages.png(64, 64, false));
        JsonNode page = newClient().get("/api/public/barbershops/" + shop.slug()).json();
        String logo = page.path("logoUrl").asString();
        String photo = page.path("barbers").get(0).path("photoUrl").asString();
        assertThat(logo).startsWith("/api/public/barbershops/" + shop.slug() + "/media/");
        ApiClient visitor = newClient();
        ApiClient.BinaryResponse image = visitor.getBytes(logo);
        assertThat(image.status()).isEqualTo(200);
        assertThat(image.headers().firstValue("Content-Type").orElse("")).startsWith("image/");
        assertThat(visitor.getBytes(photo).status()).isEqualTo(200);

        shop.owner().put("/api/barbers/" + shop.barberA() + "/status", Map.of("status", "INACTIVE"));
        assertThat(visitor.getBytes(photo).status()).isEqualTo(404);
        // Imagem de outra barbearia pelo slug desta.
        Shop other = openShop();
        other.owner().putFile("/api/tenant/logo", "logo.png", "image/png", TestImages.png(64, 64, false));
        String otherLogo = newClient().get("/api/public/barbershops/" + other.slug()).json().path("logoUrl").asString();
        String mediaId = otherLogo.substring(otherLogo.lastIndexOf('/') + 1);
        assertThat(visitor.getBytes("/api/public/barbershops/" + shop.slug() + "/media/" + mediaId).status()).isEqualTo(404);
    }

    @Test
    void cannotUseAnotherBarbershopsIds() {
        Shop a = openShop();
        Shop b = openShop();
        ApiClient visitor = newClient();
        assertCode(visitor.get("/api/public/barbershops/" + b.slug() + "/availability?serviceId=" + a.serviceId()
                + "&date=" + futureDate()), 422, "INVALID_SERVICE");
        assertCode(visitor.post(bookingPath(b.slug()), booking(a.serviceId(), null, futureDate(), "10:00", "X",
                uniquePhone(), anyEmail())), 422, "INVALID_SERVICE");
        assertCode(visitor.post(bookingPath(b.slug()), booking(b.serviceId(), a.barberA(), futureDate(), "10:00", "X",
                uniquePhone(), anyEmail())), 422, "BARBER_UNAVAILABLE");

        // Membro logado de A agendando na página de B: grava em B, sem autoria de A.
        ApiClient.Response booked = a.owner().post(bookingPath(b.slug()),
                booking(b.serviceId(), null, futureDate(), "10:00", "Dono de A", uniquePhone(), anyEmail()));
        assertThat(booked.status()).isEqualTo(201);
        assertThat(ownerJdbc().queryForObject("select count(*) from appointments where tenant_id = ?", Integer.class,
                a.tenant().tenantId())).isZero();
        assertThat(ownerJdbc().queryForObject("select count(*) from appointments where tenant_id = ? and created_by is null",
                Integer.class, b.tenant().tenantId())).isEqualTo(1);
    }

    // ---------------------------------------------------------------- apoio

    private static String bookingPath(String slug) {
        return "/api/public/barbershops/" + slug + "/appointments";
    }

    private static String anyEmail() {
        return unique("cliente") + "@teste.com";
    }

    private static Map<String, Object> booking(UUID service, UUID barber, LocalDate date, String time, String name,
                                               String phone, String email) {
        Map<String, Object> body = new HashMap<>();
        body.put("serviceId", service);
        body.put("barberId", barber);
        body.put("date", date.toString());
        body.put("time", time);
        body.put("name", name);
        body.put("phone", phone);
        body.put("email", email);
        body.put("requestId", UUID.randomUUID());
        return body;
    }

    private static List<String> times(ApiClient client, String slug, UUID service, UUID barber, LocalDate date) {
        ApiClient.Response res = client.get("/api/public/barbershops/" + slug + "/availability?serviceId=" + service
                + "&date=" + date + (barber == null ? "" : "&barberId=" + barber));
        assertThat(res.status()).as("%s", res.json()).isEqualTo(200);
        List<String> times = new ArrayList<>();
        res.json().path("times").forEach(t -> times.add(LocalTime.parse(t.asString()).toString()));
        return times;
    }

    private static void assertCode(ApiClient.Response res, int status, String code) {
        assertThat(res.status()).as("%s", res.json()).isEqualTo(status);
        assertThat(res.code()).isEqualTo(code);
    }
}
