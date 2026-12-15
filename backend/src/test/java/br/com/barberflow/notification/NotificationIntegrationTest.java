package br.com.barberflow.notification;

import static org.assertj.core.api.Assertions.assertThat;

import br.com.barberflow.shared.mail.EmailSender.EmailMessage;
import br.com.barberflow.shared.tenancy.TenantTransactions;
import br.com.barberflow.support.ApiClient;
import br.com.barberflow.support.IntegrationTest;
import br.com.barberflow.support.RecordingEmailSender;
import br.com.barberflow.support.Settings;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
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

    /** Barbearia aberta (sem WhatsApp) e um cliente com e-mail. */
    private record Scenario(Shop shop, UUID customer, String email) {}

    private Scenario scenario() {
        Shop shop = openShop();
        String email = unique("carla") + "@teste.com";
        return new Scenario(shop, createCustomerWithEmail(shop.owner(), "Carla Souza", email), email);
    }

    @Test
    void confirmationIsQueuedWithTheBookingAndSentByEmail() {
        Scenario s = scenario();
        LocalDate date = futureDate();
        String id = book(s, s.customer(), date, "10:00");

        List<Map<String, Object>> queued = outbox(s);
        assertThat(queued).hasSize(1);
        assertThat(queued.getFirst()).containsEntry("kind", "CONFIRMATION").containsEntry("status", "PENDING");
        assertThat(mail.countTo(s.email())).isZero(); // só sai em segundo plano

        dispatcher.dispatch(Instant.now());

        assertThat(outbox(s).getFirst()).containsEntry("status", "SENT").containsEntry("attempts", 1);
        assertThat(mail.countTo(s.email())).isEqualTo(1);
        EmailMessage sent = mail.lastTo(s.email()).orElseThrow();
        assertThat(sent.subject()).isEqualTo("Agendamento confirmado na Barbearia " + s.shop().slug());
        assertThat(sent.textBody())
                .startsWith("Olá, Carla.")
                .contains("está confirmado")
                .contains("Serviço: Corte")
                .contains(date.format(DateTimeFormatter.ofPattern("dd/MM/yyyy")))
                .contains("Horário: 10:00")
                .contains("Profissional: Ana");

        JsonNode history = s.shop().owner().get("/api/notifications").json();
        assertThat(history.path("total").asLong()).isEqualTo(1);
        JsonNode item = history.path("items").path(0);
        assertThat(item.path("kind").asString()).isEqualTo("CONFIRMATION");
        assertThat(item.path("status").asString()).isEqualTo("SENT");
        assertThat(item.path("customerName").asString()).isEqualTo("Carla Souza");
        assertThat(item.path("appointmentId").asString()).isEqualTo(id);
        assertThat(item.path("deliveryStatus").isNull()).isTrue();

        // Outra barbearia não vê o histórico desta.
        assertThat(scenario().shop().owner().get("/api/notifications").json().path("total").asLong()).isZero();
    }

    @Test
    void nothingIsQueuedWithoutEmailOrWhenDisabled() {
        Scenario s = scenario();
        UUID noEmail = createCustomer(s.shop().owner(), "Sem E-mail");
        book(s, noEmail, futureDate(), "09:00");
        assertThat(outbox(s)).isEmpty();

        Map<String, Object> prefs = preferences(false, true, true, true, 24, true, 2);
        assertThat(s.shop().owner().put("/api/notifications/preferences", prefs).status()).isEqualTo(200);
        book(s, s.customer(), futureDate(), "10:00");
        assertThat(outbox(s)).isEmpty();

        // E-mail retirado do cadastro depois de entrar na fila: não envia.
        assertThat(s.shop().owner().put("/api/notifications/preferences",
                preferences(true, true, true, true, 24, true, 2)).status()).isEqualTo(200);
        String laterEmail = unique("depois") + "@teste.com";
        UUID later = createCustomerWithEmail(s.shop().owner(), "Depois Remove", laterEmail);
        book(s, later, futureDate(), "11:00");
        ApiClient.Response removed = s.shop().owner().put("/api/customers/" + later, Map.of(
                "name", "Depois Remove", "phone", ownerJdbc().queryForObject(
                        "select phone from customers where id = ?", String.class, later)));
        assertThat(removed.status()).isEqualTo(200);
        dispatcher.dispatch(Instant.now());
        assertThat(outbox(s)).singleElement().satisfies(row -> assertThat(row)
                .containsEntry("status", "SKIPPED").containsEntry("last_error", "NO_EMAIL"));
        assertThat(mail.attemptsTo(laterEmail)).isZero();
    }

    @Test
    void onlineBookingNotifiesTheEmailGivenWhenConfirmed() {
        Scenario s = scenario();
        Map<String, Object> settings = Settings.body(true);
        settings.put("autoConfirmAppointments", false);
        assertThat(s.shop().owner().put("/api/tenant/settings", settings).status()).isEqualTo(200);

        // Cliente já cadastrado (pelo telefone) informa outro e-mail na página pública.
        String phone = ownerJdbc().queryForObject("select phone from customers where id = ?", String.class,
                s.customer());
        String typed = unique("online") + "@teste.com";
        Map<String, Object> body = new HashMap<>();
        body.put("serviceId", s.shop().serviceId());
        body.put("barberId", s.shop().barberA());
        body.put("date", futureDate().toString());
        body.put("time", "10:00");
        body.put("name", "Carla Online");
        body.put("phone", phone.substring(2));
        body.put("email", typed.toUpperCase());
        body.put("requestId", UUID.randomUUID());
        ApiClient.Response booked = newClient().post("/api/public/barbershops/" + s.shop().slug() + "/appointments", body);
        assertThat(booked.status()).as("%s", booked.json()).isEqualTo(201);
        assertThat(outbox(s)).isEmpty(); // pendente de aprovação: ainda não há o que confirmar

        String id = ownerJdbc().queryForObject("select id::text from appointments where tenant_id = ? and status = 'PENDING'",
                String.class, s.shop().tenant().tenantId());
        assertThat(status(s, id, "CONFIRMED", null).status()).isEqualTo(200);
        assertThat(outbox(s)).singleElement().satisfies(row -> assertThat(row).containsEntry("kind", "CONFIRMATION"));

        dispatcher.dispatch(Instant.now());
        assertThat(mail.lastTo(typed)).hasValueSatisfying(m -> assertThat(m.subject()).startsWith("Agendamento confirmado"));
        assertThat(mail.countTo(s.email())).isZero(); // o e-mail do cadastro não foi trocado nem usado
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
        assertThat(mail.allTo(s.email())).singleElement().satisfies(m -> {
            assertThat(m.subject()).contains("foi alterado");
            assertThat(m.textBody()).contains("Horário: 11:00").contains("Profissional: Bruno");
        });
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
        assertThat(mail.allTo(s.email())).extracting(m -> m.subject().substring(0, m.subject().indexOf(" na ")))
                .containsExactly("Agendamento confirmado", "Lembrete: seu horário", "Agendamento cancelado");
        assertThat(mail.lastTo(s.email()).orElseThrow().textBody())
                .contains("/b/" + s.shop().slug()); // link para marcar de novo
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
        mail.failNext(s.email(), RecordingEmailSender.temporary());
        book(s, s.customer(), futureDate(), "10:00");
        Instant now = Instant.now();

        dispatcher.dispatch(now);
        Map<String, Object> row = outbox(s).getFirst();
        assertThat(row).containsEntry("status", "PENDING").containsEntry("attempts", 1);
        assertThat((String) row.get("last_error")).isEqualTo("Servidor de e-mail indisponível");
        assertThat(((Timestamp) row.get("next_attempt_at")).toInstant()).isAfter(now.plusSeconds(50));
        dispatcher.dispatch(now.plusSeconds(10)); // ainda não é hora
        assertThat(mail.attemptsTo(s.email())).isEqualTo(1);
        dispatcher.dispatch(now.plus(Duration.ofMinutes(2)));
        assertThat(outbox(s).getFirst()).containsEntry("status", "SENT").containsEntry("attempts", 2);

        // Falha contínua: desiste após 5 tentativas (sem ciclo infinito).
        String otherEmail = unique("outro") + "@teste.com";
        UUID another = createCustomerWithEmail(s.shop().owner(), "Outro Cliente", otherEmail);
        mail.failNext(otherEmail, RecordingEmailSender.temporary(), RecordingEmailSender.temporary(),
                RecordingEmailSender.temporary(), RecordingEmailSender.temporary(), RecordingEmailSender.temporary(),
                RecordingEmailSender.temporary());
        book(s, another, futureDate(), "11:00");
        Instant t = Instant.now();
        for (int i = 0; i < 7; i++) {
            dispatcher.dispatch(t);
            t = t.plus(Duration.ofHours(2));
        }
        assertThat(outbox(s).get(1)).containsEntry("status", "FAILED").containsEntry("attempts", 5);
        assertThat(mail.attemptsTo(otherEmail)).isEqualTo(5);
        assertThat(mail.countTo(otherEmail)).isZero();
    }

    @Test
    void rejectedAddressesAreNotRetried() {
        Scenario s = scenario();
        mail.failNext(s.email(), RecordingEmailSender.permanent());
        book(s, s.customer(), futureDate(), "10:00");
        dispatcher.dispatch(Instant.now());
        dispatcher.dispatch(Instant.now().plus(Duration.ofHours(1)));
        assertThat(outbox(s).getFirst()).containsEntry("status", "FAILED").containsEntry("attempts", 1)
                .containsEntry("last_error", "Endereço de e-mail inválido ou recusado");
        assertThat(mail.attemptsTo(s.email())).isEqualTo(1);

        JsonNode problems = s.shop().owner().get("/api/notifications?status=FAILED").json();
        assertThat(problems.path("items").path(0).path("detail").asString()).contains("inválido");
    }

    @Test
    void onlyTheOwnerManagesNotifications() {
        Scenario s = scenario();
        String managerEmail = unique("gerente") + "@teste.com";
        addMember(s.shop().tenant().tenantId(), managerEmail, "MANAGER");
        ApiClient manager = login(managerEmail, DEFAULT_PASSWORD);
        assertThat(manager.get("/api/notifications").status()).isEqualTo(403);
        assertThat(manager.get("/api/notifications/preferences").status()).isEqualTo(403);
        assertThat(s.shop().owner().get("/api/notifications/preferences").status()).isEqualTo(200);
    }

    @Test
    void parallelDispatchersNeverSendTheSameNotificationTwice() throws Exception {
        Scenario s = scenario();
        LocalDate date = futureDate();
        String prefix = unique("lote");
        for (int i = 0; i < 8; i++) {
            UUID customer = createCustomerWithEmail(s.shop().owner(), "Cliente " + i, prefix + i + "@teste.com");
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
        for (int i = 0; i < 8; i++) {
            assertThat(mail.countTo(prefix + i + "@teste.com")).isEqualTo(1);
        }
    }

    // ------------------------------------------------------------------ apoio

    private UUID createCustomerWithEmail(ApiClient owner, String name, String email) {
        ApiClient.Response res = owner.post("/api/customers", Map.of("name", name, "phone", uniquePhone(),
                "email", email));
        assertThat(res.status()).as("cliente: %s", res.json()).isEqualTo(201);
        return UUID.fromString(res.json().path("id").asString());
    }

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
}
