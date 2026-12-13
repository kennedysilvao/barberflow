package br.com.barberflow.notification;

import static org.assertj.core.api.Assertions.assertThat;

import br.com.barberflow.shared.tenancy.TenantTransactions;
import br.com.barberflow.support.ApiClient;
import br.com.barberflow.support.IntegrationTest;
import br.com.barberflow.support.MetaStub;
import br.com.barberflow.support.Settings;
import br.com.barberflow.whatsapp.WebhookSignature;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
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
import org.springframework.beans.factory.annotation.Autowired;
import tools.jackson.databind.JsonNode;

class NotificationIntegrationTest extends IntegrationTest {

    @Autowired
    private NotificationDispatcher dispatcher;

    @Autowired
    private NotificationPlanner planner;

    @Autowired
    private TenantTransactions tx;

    private final HttpClient http = HttpClient.newHttpClient();

    /** Barbearia aberta, com WhatsApp conectado e um cliente que autorizou mensagens. */
    private record Scenario(Shop shop, MetaStub.Account account, UUID customer, String customerPhone) {}

    private Scenario scenario() {
        Shop shop = openShop();
        MetaStub.Account account = connectWhatsApp(superAdmin(), shop.tenant().tenantId());
        String phone = uniquePhone();
        ApiClient.Response res = shop.owner().post("/api/customers", Map.of("name", "Carla Souza", "phone", phone,
                "whatsappOptIn", true));
        assertThat(res.status()).isEqualTo(201);
        return new Scenario(shop, account, UUID.fromString(res.json().path("id").asString()),
                res.json().path("phone").asString());
    }

    @Test
    void confirmationIsQueuedWithTheBookingAndSentAsATemplate() throws Exception {
        Scenario s = scenario();
        LocalDate date = futureDate();
        String id = book(s, s.customer(), date, "10:00");

        List<Map<String, Object>> queued = outbox(s);
        assertThat(queued).hasSize(1);
        assertThat(queued.getFirst()).containsEntry("kind", "CONFIRMATION").containsEntry("status", "PENDING");

        dispatcher.dispatch(Instant.now());

        assertThat(outbox(s).getFirst()).containsEntry("status", "SENT").containsEntry("attempts", 1);
        List<MetaStub.Recorded> sends = META.sends(s.account().phoneNumberId());
        assertThat(sends).hasSize(1);
        JsonNode body = sends.getFirst().body();
        assertThat(sends.getFirst().authorization()).isEqualTo("Bearer " + s.account().token());
        assertThat(body.path("messaging_product").asString()).isEqualTo("whatsapp");
        assertThat(body.path("to").asString()).isEqualTo(s.customerPhone());
        assertThat(body.path("type").asString()).isEqualTo("template");
        assertThat(body.path("template").path("name").asString()).isEqualTo("appointment_confirmation");
        assertThat(body.path("template").path("language").path("code").asString()).isEqualTo("pt_BR");
        List<String> params = new ArrayList<>();
        body.path("template").path("components").path(0).path("parameters").forEach(p -> params.add(p.path("text").asString()));
        assertThat(params).containsExactly("Carla", "Barbearia " + s.shop().slug(), "Corte",
                date.format(DateTimeFormatter.ofPattern("dd/MM/yyyy")), "10:00", "Ana");

        String wamid = ownerJdbc().queryForObject("select wamid from whatsapp_messages where tenant_id = ?",
                String.class, s.shop().tenant().tenantId());
        assertThat(wamid).startsWith("wamid.");

        // Webhooks de entrega: avançam o status; repetido ou fora de ordem não regride.
        webhook(s.account().phoneNumberId(), wamid, "delivered");
        webhook(s.account().phoneNumberId(), wamid, "read");
        webhook(s.account().phoneNumberId(), wamid, "delivered");
        JsonNode history = s.shop().owner().get("/api/notifications").json();
        assertThat(history.path("total").asLong()).isEqualTo(1);
        JsonNode item = history.path("items").path(0);
        assertThat(item.path("kind").asString()).isEqualTo("CONFIRMATION");
        assertThat(item.path("deliveryStatus").asString()).isEqualTo("READ");
        assertThat(item.path("customerName").asString()).isEqualTo("Carla Souza");
        assertThat(item.path("appointmentId").asString()).isEqualTo(id);

        // Outra barbearia não altera mensagens desta, mesmo conhecendo o wamid.
        Scenario other = scenario();
        webhook(other.account().phoneNumberId(), wamid, "failed");
        assertThat(ownerJdbc().queryForObject("select status from whatsapp_messages where wamid = ?", String.class,
                wamid)).isEqualTo("READ");
        assertThat(other.shop().owner().get("/api/notifications").json().path("total").asLong()).isZero();
    }

    @Test
    void nothingIsQueuedWithoutConsentIntegrationOrWhenDisabled() {
        Scenario s = scenario();
        UUID noConsent = createCustomer(s.shop().owner(), "Sem Autorização");
        book(s, noConsent, futureDate(), "09:00");
        assertThat(outbox(s)).isEmpty();

        Map<String, Object> prefs = preferences(false, true, true, true, 24, true, 2);
        assertThat(s.shop().owner().put("/api/notifications/preferences", prefs).status()).isEqualTo(200);
        book(s, s.customer(), futureDate(), "10:00");
        assertThat(outbox(s)).isEmpty();

        Shop withoutWhatsApp = openShop();
        UUID customer = createOptedInCustomer(withoutWhatsApp.owner(), "Cliente");
        assertThat(staffBooking(withoutWhatsApp.owner(), customer, withoutWhatsApp.serviceId(),
                withoutWhatsApp.barberA(), futureDate(), "10:00").status()).isEqualTo(201);
        assertThat(ownerJdbc().queryForObject("select count(*) from notification_outbox where tenant_id = ?",
                Long.class, withoutWhatsApp.tenant().tenantId())).isZero();

        // Consentimento retirado depois de entrar na fila: não envia.
        Map<String, Object> enable = preferences(true, true, true, true, 24, true, 2);
        s.shop().owner().put("/api/notifications/preferences", enable);
        UUID later = createOptedInCustomer(s.shop().owner(), "Depois Desiste");
        book(s, later, futureDate(), "11:00");
        ApiClient.Response revoke = s.shop().owner().put("/api/customers/" + later, Map.of(
                "name", "Depois Desiste", "phone", ownerJdbc().queryForObject(
                        "select phone from customers where id = ?", String.class, later), "whatsappOptIn", false));
        assertThat(revoke.status()).isEqualTo(200);
        dispatcher.dispatch(Instant.now());
        assertThat(outbox(s)).singleElement().satisfies(row -> assertThat(row)
                .containsEntry("status", "SKIPPED").containsEntry("last_error", "NO_CONSENT"));
        assertThat(META.sends(s.account().phoneNumberId())).isEmpty();
    }

    @Test
    void onlineBookingNotifiesWhenConfirmed() {
        Scenario s = scenario();
        Map<String, Object> settings = Settings.body(true);
        settings.put("autoConfirmAppointments", false);
        assertThat(s.shop().owner().put("/api/tenant/settings", settings).status()).isEqualTo(200);

        Map<String, Object> body = new HashMap<>();
        body.put("serviceId", s.shop().serviceId());
        body.put("barberId", s.shop().barberA());
        body.put("date", futureDate().toString());
        body.put("time", "10:00");
        body.put("name", "Diego Online");
        body.put("phone", uniquePhone());
        body.put("whatsappOptIn", true);
        body.put("requestId", UUID.randomUUID());
        ApiClient.Response booked = newClient().post("/api/public/barbershops/" + s.shop().slug() + "/appointments", body);
        assertThat(booked.status()).as("%s", booked.json()).isEqualTo(201);
        assertThat(outbox(s)).isEmpty(); // pendente de aprovação: ainda não há o que confirmar

        String id = ownerJdbc().queryForObject("select id::text from appointments where tenant_id = ? and status = 'PENDING'",
                String.class, s.shop().tenant().tenantId());
        assertThat(status(s, id, "CONFIRMED", null).status()).isEqualTo(200);
        assertThat(outbox(s)).singleElement().satisfies(row -> assertThat(row).containsEntry("kind", "CONFIRMATION"));
    }

    @Test
    void reschedulingDropsTheOldConfirmationAndSendsTheNewTime() {
        Scenario s = scenario();
        LocalDate date = futureDate();
        String id = book(s, s.customer(), date, "10:00");
        Map<String, Object> change = new HashMap<>();
        change.put("serviceId", s.shop().serviceId());
        change.put("barberId", s.shop().barberB());
        change.put("date", date.toString());
        change.put("time", "11:00");
        assertThat(s.shop().owner().put("/api/appointments/" + id, change).status()).isEqualTo(200);

        dispatcher.dispatch(Instant.now());

        List<Map<String, Object>> rows = outbox(s);
        assertThat(rows).extracting(r -> r.get("kind") + ":" + r.get("status") + ":" + r.get("last_error"))
                .containsExactly("CONFIRMATION:SKIPPED:STALE", "RESCHEDULE:SENT:null");
        List<MetaStub.Recorded> sends = META.sends(s.account().phoneNumberId());
        assertThat(sends).hasSize(1);
        JsonNode template = sends.getFirst().body().path("template");
        assertThat(template.path("name").asString()).isEqualTo("appointment_rescheduled");
        assertThat(template.path("components").path(0).path("parameters").path(4).path("text").asString())
                .isEqualTo("11:00");
        assertThat(template.path("components").path(0).path("parameters").path(5).path("text").asString())
                .isEqualTo("Bruno");
    }

    @Test
    void remindersAreCreatedOnceAtTheirTimeAndNotAfterCancellation() {
        Scenario s = scenario();
        String id = book(s, s.customer(), futureDate(), "10:00");
        dispatcher.dispatch(Instant.now()); // confirmação
        Instant start = startsAt(id);
        UUID tenant = s.shop().tenant().tenantId();

        assertThat(plan(tenant, start.minus(Duration.ofHours(25)))).isZero();
        assertThat(plan(tenant, start.minus(Duration.ofHours(24)))).isEqualTo(1);
        assertThat(plan(tenant, start.minus(Duration.ofHours(24)).plusSeconds(60))).isZero(); // sem duplicata
        dispatcher.dispatch(start.minus(Duration.ofHours(24)));

        assertThat(plan(tenant, start.minus(Duration.ofHours(2)))).isEqualTo(1);
        assertThat(status(s, id, "CANCELLED", "Cliente pediu").status()).isEqualTo(200);
        dispatcher.dispatch(start.minus(Duration.ofHours(2)));

        assertThat(outbox(s)).extracting(r -> r.get("kind") + ":" + r.get("status"))
                .containsExactly("CONFIRMATION:SENT", "REMINDER:SENT", "REMINDER:SKIPPED", "CANCELLATION:SENT");
        assertThat(META.sends(s.account().phoneNumberId()))
                .extracting(r -> r.body().path("template").path("name").asString())
                .containsExactly("appointment_confirmation", "appointment_reminder", "appointment_cancelled");
    }

    @Test
    void noReminderWhenTheTimeWasBookedAfterTheReminderMoment() {
        Scenario s = scenario();
        String id = book(s, s.customer(), futureDate(), "10:00");
        Instant start = startsAt(id);
        // Simula um horário marcado 23 h antes do início.
        ownerJdbc().update("update appointments set schedule_changed_at = ? where id = ?",
                Timestamp.from(start.minus(Duration.ofHours(23))), UUID.fromString(id));
        assertThat(plan(s.shop().tenant().tenantId(), start.minus(Duration.ofHours(24)))).isZero();
        assertThat(plan(s.shop().tenant().tenantId(), start.minus(Duration.ofHours(2)))).isEqualTo(1);

        // Antecedências configuráveis.
        Map<String, Object> prefs = preferences(true, true, true, true, 48, false, 2);
        assertThat(s.shop().owner().put("/api/notifications/preferences", prefs).json()
                .path("firstReminderHours").asInt()).isEqualTo(48);
        assertThat(s.shop().owner().put("/api/notifications/preferences",
                preferences(true, true, true, true, 3, true, 3)).code()).isEqualTo("DUPLICATE_REMINDER");
        assertThat(s.shop().owner().put("/api/notifications/preferences",
                preferences(true, true, true, true, 200, true, 3)).code()).isEqualTo("INVALID_REMINDER");
    }

    @Test
    void temporaryFailuresAreRetriedWithBackoffUpToTheLimit() {
        Scenario s = scenario();
        META.failNextSends(s.account().phoneNumberId(), new MetaStub.Failure(500, 131000, "Something went wrong"));
        book(s, s.customer(), futureDate(), "10:00");
        Instant now = Instant.now();

        dispatcher.dispatch(now);
        Map<String, Object> row = outbox(s).getFirst();
        assertThat(row).containsEntry("status", "PENDING").containsEntry("attempts", 1);
        assertThat(((Timestamp) row.get("next_attempt_at")).toInstant()).isAfter(now.plusSeconds(50));
        dispatcher.dispatch(now.plusSeconds(10)); // ainda não é hora
        assertThat(META.sends(s.account().phoneNumberId())).hasSize(1);
        dispatcher.dispatch(now.plus(Duration.ofMinutes(2)));
        assertThat(outbox(s).getFirst()).containsEntry("status", "SENT").containsEntry("attempts", 2);

        // Falha contínua: desiste após 5 tentativas (sem ciclo infinito).
        UUID another = createOptedInCustomer(s.shop().owner(), "Outro Cliente");
        MetaStub.Failure down = new MetaStub.Failure(503, 2, "Service temporarily unavailable");
        META.failNextSends(s.account().phoneNumberId(), down, down, down, down, down, down);
        book(s, another, futureDate(), "11:00");
        Instant t = Instant.now();
        for (int i = 0; i < 7; i++) {
            dispatcher.dispatch(t);
            t = t.plus(Duration.ofHours(2));
        }
        Map<String, Object> failed = outbox(s).get(1);
        assertThat(failed).containsEntry("status", "FAILED").containsEntry("attempts", 5);
        assertThat(META.sends(s.account().phoneNumberId())).hasSize(2 + 5);
        assertThat(ownerJdbc().queryForObject("select status from whatsapp_messages where reference_id = ?",
                String.class, failed.get("id"))).isEqualTo("FAILED");
    }

    @Test
    void permanentErrorsAreNotRetried() {
        Scenario s = scenario();
        META.failNextSends(s.account().phoneNumberId(),
                new MetaStub.Failure(400, 132001, "Template name does not exist in the translation"));
        book(s, s.customer(), futureDate(), "10:00");
        dispatcher.dispatch(Instant.now());
        dispatcher.dispatch(Instant.now().plus(Duration.ofHours(1)));
        assertThat(outbox(s).getFirst()).containsEntry("status", "FAILED").containsEntry("attempts", 1);
        assertThat((String) outbox(s).getFirst().get("last_error")).contains("does not exist");
        assertThat(META.sends(s.account().phoneNumberId())).hasSize(1);

        JsonNode failures = superAdmin().get("/api/admin/whatsapp/" + s.shop().tenant().tenantId()).json()
                .path("failures");
        assertThat(failures.path(0).path("errorCode").asInt()).isEqualTo(132001);
    }

    @Test
    void rejectedTokenPausesTheQueueUntilTheIntegrationIsFixed() {
        Scenario s = scenario();
        META.failNextSends(s.account().phoneNumberId(), new MetaStub.Failure(401, 190, "Error validating access token"));
        book(s, s.customer(), futureDate(), "10:00");
        Instant now = Instant.now();
        dispatcher.dispatch(now);

        assertThat(outbox(s).getFirst()).containsEntry("status", "PENDING").containsEntry("attempts", 0);
        assertThat(s.shop().owner().get("/api/whatsapp").json().path("status").asString()).isEqualTo("ERROR");
        dispatcher.dispatch(now.plus(Duration.ofMinutes(15)));
        assertThat(META.sends(s.account().phoneNumberId())).hasSize(1); // pausado: não tenta com integração em erro

        ApiClient admin = superAdmin();
        assertThat(admin.post("/api/admin/whatsapp/" + s.shop().tenant().tenantId() + "/validate", Map.of())
                .json().path("integration").path("status").asString()).isEqualTo("CONNECTED");
        dispatcher.dispatch(now.plus(Duration.ofMinutes(30)));
        assertThat(outbox(s).getFirst()).containsEntry("status", "SENT");
    }

    @Test
    void parallelDispatchersNeverSendTheSameNotificationTwice() throws Exception {
        Scenario s = scenario();
        LocalDate date = futureDate();
        for (int i = 0; i < 8; i++) {
            UUID customer = createOptedInCustomer(s.shop().owner(), "Cliente " + i);
            book(s, customer, date, String.format("%02d:%02d", 9 + i / 2, (i % 2) * 30));
        }
        ExecutorService pool = Executors.newFixedThreadPool(4);
        try {
            Instant now = Instant.now();
            List<Callable<Integer>> jobs = List.of(() -> dispatcher.dispatch(now), () -> dispatcher.dispatch(now),
                    () -> dispatcher.dispatch(now), () -> dispatcher.dispatch(now));
            for (Future<Integer> f : pool.invokeAll(jobs)) {
                f.get();
            }
        } finally {
            pool.shutdown();
        }
        assertThat(outbox(s)).hasSize(8).allSatisfy(r -> assertThat(r).containsEntry("status", "SENT"));
        assertThat(META.sends(s.account().phoneNumberId())).hasSize(8);
    }

    // ------------------------------------------------------------------ apoio

    private String book(Scenario s, UUID customer, LocalDate date, String time) {
        ApiClient.Response res = staffBooking(s.shop().owner(), customer, s.shop().serviceId(), s.shop().barberA(),
                date, time);
        assertThat(res.status()).as("%s", res.json()).isEqualTo(201);
        return res.json().path("id").asString();
    }

    private ApiClient.Response status(Scenario s, String id, String status, String reason) {
        Map<String, Object> body = new HashMap<>();
        body.put("status", status);
        body.put("reason", reason);
        return s.shop().owner().post("/api/appointments/" + id + "/status", body);
    }

    private List<Map<String, Object>> outbox(Scenario s) {
        return ownerJdbc().queryForList("select id, kind, status, attempts, last_error, next_attempt_at "
                + "from notification_outbox where tenant_id = ? order by created_at, kind", s.shop().tenant().tenantId());
    }

    private Instant startsAt(String id) {
        return ownerJdbc().queryForObject("select starts_at from appointments where id = ?", Timestamp.class,
                UUID.fromString(id)).toInstant();
    }

    private int plan(UUID tenantId, Instant now) {
        return tx.inTenant(tenantId, () -> planner.planReminders(now));
    }

    private static Map<String, Object> preferences(boolean confirmation, boolean reschedule, boolean cancellation,
                                                   boolean first, int firstHours, boolean second, int secondHours) {
        Map<String, Object> body = new HashMap<>();
        body.put("confirmation", confirmation);
        body.put("reschedule", reschedule);
        body.put("cancellation", cancellation);
        body.put("firstReminder", first);
        body.put("firstReminderHours", firstHours);
        body.put("secondReminder", second);
        body.put("secondReminderHours", secondHours);
        return body;
    }

    private void webhook(String phoneNumberId, String wamid, String status) throws Exception {
        String body = """
                {"object":"whatsapp_business_account","entry":[{"id":"1","changes":[{"field":"messages","value":{
                  "messaging_product":"whatsapp",
                  "metadata":{"display_phone_number":"551140000000","phone_number_id":"%s"},
                  "statuses":[{"id":"%s","status":"%s","timestamp":"%d","recipient_id":"5511999990000",
                    "errors":[{"code":131026,"title":"Message undeliverable"}]}]}}]}]}
                """.formatted(phoneNumberId, wamid, status, Instant.now().getEpochSecond());
        HttpResponse<String> res = http.send(HttpRequest.newBuilder(
                        URI.create("http://localhost:" + port + "/api/webhooks/whatsapp"))
                .header("Content-Type", "application/json")
                .header("X-Hub-Signature-256", WebhookSignature.sign(body.getBytes(StandardCharsets.UTF_8), META_APP_SECRET))
                .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8)).build(),
                HttpResponse.BodyHandlers.ofString());
        assertThat(res.statusCode()).isEqualTo(200);
    }
}
