package br.com.barberflow.privacy;

import static org.assertj.core.api.Assertions.assertThat;

import br.com.barberflow.support.ApiClient;
import br.com.barberflow.support.IntegrationTest;
import br.com.barberflow.support.MetaStub;
import br.com.barberflow.whatsapp.WebhookSignature;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import tools.jackson.databind.JsonNode;

/**
 * LGPD: pedido de exclusão pelo link do cliente, anonimização pela barbearia,
 * recusa fundamentada, descadastro pelo WhatsApp e limpeza por prazo.
 */
class PrivacyIntegrationTest extends IntegrationTest {

    @Autowired
    private RetentionJob retention;

    private final HttpClient http = HttpClient.newHttpClient();

    @Test
    void customerAsksThroughTheLinkAndTheOwnerErasesThePersonalData() {
        Shop shop = openShop();
        ApiClient visitor = newClient();
        String phone = uniquePhone();
        ApiClient.Response booked = visitor.post(bookingPath(shop.slug()),
                onlineBooking(shop, futureDate(), "10:00", "Paulo Privado", phone, "Tenho alergia a lâmina"));
        assertThat(booked.status()).isEqualTo(201);
        String token = booked.json().path("manageToken").asString();

        // Pedido pelo link: repetido não duplica; token desconhecido não revela nada.
        assertThat(visitor.post("/api/public/appointments/data-deletion", Map.of("token", token)).status()).isEqualTo(202);
        assertThat(newClient().post("/api/public/appointments/data-deletion", Map.of("token", token)).status())
                .isEqualTo(202);
        assertThat(visitor.post("/api/public/appointments/data-deletion", Map.of("token", token + "x")).status())
                .isEqualTo(404);
        assertThat(ownerJdbc().queryForObject("select count(*) from data_deletion_requests where tenant_id = ?",
                Integer.class, shop.tenant().tenantId())).isEqualTo(1);

        // Só o proprietário vê e atende.
        ApiClient manager = login(memberEmail(shop, "MANAGER"), DEFAULT_PASSWORD);
        assertThat(manager.get("/api/privacy/requests").status()).isEqualTo(403);
        JsonNode pending = shop.owner().get("/api/privacy/requests?status=PENDING").json();
        assertThat(pending.size()).isEqualTo(1);
        assertThat(pending.path(0).path("customerName").asString()).isEqualTo("Paulo Privado");
        assertThat(pending.path(0).path("source").asString()).isEqualTo("CUSTOMER_LINK");
        UUID customerId = UUID.fromString(pending.path(0).path("customerId").asString());

        // Com agendamento em aberto, a barbearia resolve primeiro a agenda.
        ApiClient.Response blocked = shop.owner().post("/api/privacy/customers/" + customerId + "/anonymize", Map.of());
        assertThat(blocked.status()).isEqualTo(422);
        assertThat(blocked.code()).isEqualTo("CUSTOMER_HAS_OPEN_APPOINTMENTS");
        String appointment = ownerJdbc().queryForObject(
                "select id::text from appointments where tenant_id = ? and customer_id = ?", String.class,
                shop.tenant().tenantId(), customerId);
        assertThat(shop.owner().post("/api/appointments/" + appointment + "/status",
                Map.of("status", "CANCELLED", "reason", "Pedido de exclusão")).status()).isEqualTo(200);

        ApiClient.Response erased = shop.owner().post("/api/privacy/customers/" + customerId + "/anonymize", Map.of());
        assertThat(erased.status()).as("%s", erased.json()).isEqualTo(200);
        assertThat(erased.json().path("status").asString()).isEqualTo("COMPLETED");
        assertThat(erased.json().path("customerAnonymized").asBoolean()).isTrue();

        JsonNode customer = shop.owner().get("/api/customers/" + customerId).json();
        assertThat(customer.path("name").asString()).isEqualTo("Cliente removido");
        assertThat(customer.path("phone").isNull()).isTrue();
        assertThat(customer.path("whatsappOptIn").asBoolean()).isFalse();
        assertThat(customer.path("anonymizedAt").isNull()).isFalse();
        Map<String, Object> row = ownerJdbc().queryForMap("select * from appointments where id = ?::uuid", appointment);
        assertThat(row.get("notes")).isNull();
        assertThat(row.get("contact_email")).isNull();
        assertThat(customer.path("email").isNull()).isTrue();
        assertThat(row.get("manage_token_hash")).isNull();
        assertThat(row.get("price_cents")).isNotNull();
        assertThat(visitor.post("/api/public/appointments/lookup", Map.of("token", token)).status()).isEqualTo(404);

        // Nada identifica a pessoa na auditoria.
        String audit = ownerJdbc().queryForObject("select string_agg(coalesce(details::text, ''), ' ') from audit_logs "
                + "where tenant_id = ? and action in ('CUSTOMER_ANONYMIZED', 'DATA_DELETION_REQUESTED')",
                String.class, shop.tenant().tenantId());
        assertThat(audit).doesNotContain("Paulo").doesNotContain(phone.replaceAll("\\D", "").substring(2));

        // O cadastro anonimizado não volta a ser usado nem editado.
        assertThat(shop.owner().put("/api/customers/" + customerId, Map.of("name", "Paulo", "phone", phone)).code())
                .isEqualTo("CUSTOMER_ANONYMIZED");
        assertThat(staffBooking(shop.owner(), customerId, shop.serviceId(), shop.barberA(), futureDate(), "15:00")
                .code()).isEqualTo("CUSTOMER_ANONYMIZED");
        assertThat(shop.owner().post("/api/privacy/customers/" + customerId + "/anonymize", Map.of()).status())
                .isEqualTo(409);
        // A mesma pessoa pode voltar a agendar: vira um cadastro novo.
        ApiClient.Response again = newClient().post(bookingPath(shop.slug()),
                onlineBooking(shop, futureDate(), "16:00", "Paulo de Novo", phone, null));
        assertThat(again.status()).isEqualTo(201);
        assertThat(ownerJdbc().queryForObject("select count(*) from customers where tenant_id = ? and phone is not null "
                + "and name = 'Paulo de Novo'", Integer.class, shop.tenant().tenantId())).isEqualTo(1);
    }

    @Test
    void anotherBarbershopCannotSeeOrEraseTheCustomers() {
        Shop a = openShop();
        Shop b = openShop();
        UUID customer = createCustomer(a.owner(), "Cliente de A");
        assertThat(b.owner().post("/api/privacy/customers/" + customer + "/anonymize", Map.of()).status())
                .isEqualTo(404);
        assertThat(a.owner().post("/api/privacy/customers/" + customer + "/anonymize", Map.of()).status())
                .isEqualTo(200);
        assertThat(b.owner().get("/api/privacy/requests").json().size()).isZero();
        String requestId = a.owner().get("/api/privacy/requests").json().path(0).path("id").asString();
        assertThat(a.owner().get("/api/privacy/requests").json().path(0).path("source").asString()).isEqualTo("STAFF");
        assertThat(b.owner().post("/api/privacy/requests/" + requestId + "/reject", Map.of("reason", "x")).status())
                .isEqualTo(404);
    }

    @Test
    void theOwnerMayRejectWithALegalReason() {
        Shop shop = openShop();
        String token = newClient().post(bookingPath(shop.slug()),
                onlineBooking(shop, futureDate(), "11:00", "Rita Recusa", uniquePhone(), null))
                .json().path("manageToken").asString();
        assertThat(newClient().post("/api/public/appointments/data-deletion", Map.of("token", token)).status())
                .isEqualTo(202);
        String id = shop.owner().get("/api/privacy/requests?status=PENDING").json().path(0).path("id").asString();

        assertThat(shop.owner().post("/api/privacy/requests/" + id + "/reject", Map.of("reason", " ")).status())
                .isEqualTo(400);
        ApiClient.Response rejected = shop.owner().post("/api/privacy/requests/" + id + "/reject",
                Map.of("reason", "Atendimento em disputa judicial"));
        assertThat(rejected.status()).isEqualTo(200);
        assertThat(rejected.json().path("status").asString()).isEqualTo("REJECTED");
        assertThat(rejected.json().path("resolutionNote").asString()).isEqualTo("Atendimento em disputa judicial");
        assertThat(shop.owner().post("/api/privacy/requests/" + id + "/reject", Map.of("reason", "de novo")).code())
                .isEqualTo("REQUEST_ALREADY_RESOLVED");
        // Os dados continuam: a recusa não apaga nada.
        assertThat(shop.owner().get("/api/privacy/requests").json().path(0).path("customerName").asString())
                .isEqualTo("Rita Recusa");
    }

    @Test
    void replyingSairOnWhatsAppRevokesTheConsent() throws Exception {
        Shop shop = openShop();
        MetaStub.Account account = connectWhatsApp(superAdmin(), shop.tenant().tenantId());
        UUID full = createOptedInCustomer(shop.owner(), "Com Nono Dígito");
        UUID shortForm = createOptedInCustomer(shop.owner(), "Sem Nono Dígito");
        UUID chatty = createOptedInCustomer(shop.owner(), "Só Conversa");
        String fullPhone = phoneOf(full);
        String shortPhone = phoneOf(shortForm);
        String withoutNine = shortPhone.substring(0, 4) + shortPhone.substring(5);

        assertThat(inbound(account, fullPhone, "text", "  Sair ")).isEqualTo(200);
        assertThat(inbound(account, withoutNine, "button", "PARAR DE RECEBER")).isEqualTo(200);
        assertThat(inbound(account, phoneOf(chatty), "text", "Quero sair mais cedo amanhã")).isEqualTo(200);

        assertThat(optIn(full)).isFalse();
        assertThat(optIn(shortForm)).isFalse();
        assertThat(optIn(chatty)).isTrue();
        assertThat(ownerJdbc().queryForObject("select count(*) from audit_logs where tenant_id = ? "
                        + "and action = 'CUSTOMER_CONSENT_REVOKED' and details ->> 'source' = 'WHATSAPP'",
                Integer.class, shop.tenant().tenantId())).isEqualTo(2);
        // O texto recebido não fica guardado em lugar nenhum.
        assertThat(ownerJdbc().queryForObject("select count(*) from audit_logs where details::text ilike '%sair%'",
                Integer.class)).isZero();

        // Outra barbearia com o mesmo cliente não é afetada (o número da barbearia decide).
        Shop other = openShop();
        ApiClient.Response sameCustomer = other.owner().post("/api/customers",
                Map.of("name", "Mesmo Cliente", "phone", fullPhone.substring(2), "whatsappOptIn", true));
        assertThat(sameCustomer.status()).isEqualTo(201);
        assertThat(optIn(UUID.fromString(sameCustomer.json().path("id").asString()))).isTrue();
    }

    @Test
    void retentionRemovesOnlyWhatIsPastItsDeadline() {
        Shop shop = openShop();
        UUID tenant = shop.tenant().tenantId();
        Instant now = Instant.now();
        Instant old = now.minus(Duration.ofDays(400));
        Instant veryOld = now.minus(Duration.ofDays(6 * 365));
        var jdbc = ownerJdbc();
        jdbc.update("insert into whatsapp_conversations (id, tenant_id, phone, last_inbound_at) values (?, ?, ?, ?), (?, ?, ?, ?)",
                UUID.randomUUID(), tenant, "5511900000001", java.sql.Timestamp.from(old),
                UUID.randomUUID(), tenant, "5511900000002", java.sql.Timestamp.from(now));
        jdbc.update("insert into whatsapp_messages (id, tenant_id, reference_id, purpose, template_name, language, status, created_at) "
                        + "values (?, ?, ?, 'REMINDER', 't', 'pt_BR', 'SENT', ?), (?, ?, ?, 'REMINDER', 't', 'pt_BR', 'SENT', ?)",
                UUID.randomUUID(), tenant, UUID.randomUUID(), java.sql.Timestamp.from(old),
                UUID.randomUUID(), tenant, UUID.randomUUID(), java.sql.Timestamp.from(now));
        jdbc.update("insert into audit_logs (id, tenant_id, action, created_at) values (?, ?, 'OLD_EVENT', ?), (?, ?, 'NEW_EVENT', ?)",
                UUID.randomUUID(), tenant, java.sql.Timestamp.from(veryOld), UUID.randomUUID(), tenant,
                java.sql.Timestamp.from(now));
        jdbc.update("insert into password_reset_tokens (id, user_id, token_hash, expires_at) values (?, ?, ?, ?), (?, ?, ?, ?)",
                UUID.randomUUID(), shop.tenant().ownerUserId(), UUID.randomUUID().toString().getBytes(),
                java.sql.Timestamp.from(old), UUID.randomUUID(), shop.tenant().ownerUserId(),
                UUID.randomUUID().toString().getBytes(), java.sql.Timestamp.from(now.plus(Duration.ofHours(1))));
        jdbc.update("insert into team_invitations (id, tenant_id, email, full_name, role, token_hash, expires_at) "
                        + "values (?, ?, 'velho@teste.com', 'Velho', 'MANAGER', ?, ?)",
                UUID.randomUUID(), tenant, UUID.randomUUID().toString().getBytes(), java.sql.Timestamp.from(old));

        Map<String, Integer> removed = retention.purge(now);
        assertThat(removed.get("conversations")).isGreaterThanOrEqualTo(1);
        assertThat(removed.get("auditLogs")).isGreaterThanOrEqualTo(1);

        assertThat(count("select count(*) from whatsapp_conversations where tenant_id = ?", tenant)).isEqualTo(1);
        assertThat(count("select count(*) from whatsapp_messages where tenant_id = ?", tenant)).isEqualTo(1);
        assertThat(count("select count(*) from audit_logs where tenant_id = ? and action in ('OLD_EVENT', 'NEW_EVENT')",
                tenant)).isEqualTo(1);
        assertThat(count("select count(*) from password_reset_tokens where user_id = ?", shop.tenant().ownerUserId()))
                .isEqualTo(1);
        assertThat(count("select count(*) from team_invitations where tenant_id = ? and email = 'velho@teste.com'",
                tenant)).isZero();
    }

    // ------------------------------------------------------------------ apoio

    private int count(String sql, Object arg) {
        return ownerJdbc().queryForObject(sql, Integer.class, arg);
    }

    private String memberEmail(Shop shop, String role) {
        String email = unique(role.toLowerCase()) + "@teste.com";
        addMember(shop.tenant().tenantId(), email, role);
        return email;
    }

    private String phoneOf(UUID customer) {
        return ownerJdbc().queryForObject("select phone from customers where id = ?", String.class, customer);
    }

    private boolean optIn(UUID customer) {
        return Boolean.TRUE.equals(ownerJdbc().queryForObject("select whatsapp_opt_in from customers where id = ?",
                Boolean.class, customer));
    }

    private int inbound(MetaStub.Account account, String from, String type, String text) throws Exception {
        String content = type.equals("text")
                ? "\"text\":{\"body\":\"" + text + "\"}"
                : "\"button\":{\"text\":\"" + text + "\",\"payload\":\"stop\"}";
        String body = """
                {"object":"whatsapp_business_account","entry":[{"id":"%s","changes":[{"field":"messages","value":{
                  "messaging_product":"whatsapp",
                  "metadata":{"display_phone_number":"551140000000","phone_number_id":"%s"},
                  "messages":[{"from":"%s","id":"wamid.%s","timestamp":"%d","type":"%s",%s}]}}]}]}
                """.formatted(account.businessAccountId(), account.phoneNumberId(), from, UUID.randomUUID(),
                Instant.now().getEpochSecond(), type, content);
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/webhooks/whatsapp"))
                .header("Content-Type", "application/json")
                .header("X-Hub-Signature-256", WebhookSignature.sign(body.getBytes(StandardCharsets.UTF_8), META_APP_SECRET))
                .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
                .build();
        return http.send(request, HttpResponse.BodyHandlers.ofString()).statusCode();
    }

    private static String bookingPath(String slug) {
        return "/api/public/barbershops/" + slug + "/appointments";
    }

    private static Map<String, Object> onlineBooking(Shop shop, LocalDate date, String time, String name, String phone,
                                                     String notes) {
        Map<String, Object> body = new HashMap<>();
        body.put("serviceId", shop.serviceId());
        body.put("barberId", shop.barberA());
        body.put("date", date.toString());
        body.put("time", time);
        body.put("name", name);
        body.put("phone", phone);
        body.put("email", "cliente.online@teste.com");
        body.put("notes", notes);
        body.put("requestId", UUID.randomUUID());
        return body;
    }
}
