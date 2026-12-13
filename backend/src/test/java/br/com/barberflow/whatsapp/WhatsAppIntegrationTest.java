package br.com.barberflow.whatsapp;

import static org.assertj.core.api.Assertions.assertThat;

import br.com.barberflow.support.ApiClient;
import br.com.barberflow.support.IntegrationTest;
import br.com.barberflow.support.MetaStub;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class WhatsAppIntegrationTest extends IntegrationTest {

    private final HttpClient http = HttpClient.newHttpClient();

    @Test
    void superAdminConnectsAndTheTokenNeverLeavesTheBackend() {
        RegisteredTenant tenant = registerTenant();
        ApiClient admin = superAdmin();
        MetaStub.Account account = connectWhatsApp(admin, tenant.tenantId());

        ApiClient.Response detail = admin.get("/api/admin/whatsapp/" + tenant.tenantId());
        assertThat(detail.status()).isEqualTo(200);
        assertThat(detail.json().path("integration").path("tokenConfigured").asBoolean()).isTrue();
        assertThat(detail.json().path("integration").path("displayPhoneNumber").asString()).isEqualTo(account.displayPhoneNumber());
        assertThat(detail.json().path("integration").path("verifiedName").asString()).isEqualTo("Barbearia Verificada");
        assertThat(detail.json().path("templates").values().stream().map(t -> t.path("metaStatus").asString()).toList())
                .containsOnly("APPROVED");
        assertThat(detail.json().toString()).doesNotContain(account.token());

        // O token foi enviado à Meta só no header Authorization (nunca na URL).
        assertThat(META.requests()).filteredOn(r -> r.path().contains(account.phoneNumberId())
                        || r.path().contains(account.businessAccountId()))
                .isNotEmpty()
                .allSatisfy(r -> {
                    assertThat(r.authorization()).isEqualTo("Bearer " + account.token());
                    assertThat(String.valueOf(r.query())).doesNotContain(account.token());
                });

        // No banco o token está cifrado (o texto não aparece nos bytes gravados).
        byte[] stored = ownerJdbc().queryForObject(
                "select access_token_encrypted from whatsapp_integrations where tenant_id = ?", byte[].class,
                tenant.tenantId());
        assertThat(new String(stored, StandardCharsets.ISO_8859_1)).doesNotContain(account.token());

        // O proprietário vê a situação, sem IDs técnicos nem token.
        ApiClient.Response status = tenant.owner().get("/api/whatsapp");
        assertThat(status.status()).isEqualTo(200);
        assertThat(status.json().path("status").asString()).isEqualTo("CONNECTED");
        assertThat(status.json().toString()).doesNotContain(account.token()).doesNotContain(account.businessAccountId());

        // Auditoria sem o token.
        List<String> details = ownerJdbc().queryForList(
                "select coalesce(details::text, '') from audit_logs where tenant_id = ? and action like 'WHATSAPP_%'",
                String.class, tenant.tenantId());
        assertThat(details).isNotEmpty().noneMatch(d -> d.contains(account.token()));
    }

    @Test
    void validationReportsTokenAndAccountProblems() {
        RegisteredTenant tenant = registerTenant();
        ApiClient admin = superAdmin();
        MetaStub.Account account = META.register(metaId(), metaId(), "EAAcerto" + UUID.randomUUID());

        ApiClient.Response wrongToken = admin.put("/api/admin/whatsapp/" + tenant.tenantId(), Map.of(
                "phoneNumberId", account.phoneNumberId(), "businessAccountId", account.businessAccountId(),
                "accessToken", "EAAerrado" + UUID.randomUUID()));
        assertThat(wrongToken.status()).isEqualTo(200);
        assertThat(wrongToken.json().path("integration").path("status").asString()).isEqualTo("ERROR");
        assertThat(wrongToken.json().path("integration").path("lastError").asString()).contains("token");

        // Número de outra conta (WABA): recusado.
        MetaStub.Account other = META.register(metaId(), metaId(), account.token());
        ApiClient.Response mismatch = admin.put("/api/admin/whatsapp/" + tenant.tenantId(), Map.of(
                "phoneNumberId", other.phoneNumberId(), "businessAccountId", account.businessAccountId(),
                "accessToken", account.token()));
        assertThat(mismatch.json().path("integration").path("status").asString()).isEqualTo("ERROR");
        assertThat(mismatch.json().path("integration").path("lastError").asString()).contains("não pertence");

        // Corrigindo só os IDs, sem reenviar o token, a validação passa.
        Map<String, Object> idsOnly = new HashMap<>();
        idsOnly.put("phoneNumberId", account.phoneNumberId());
        idsOnly.put("businessAccountId", account.businessAccountId());
        ApiClient.Response fixed = admin.put("/api/admin/whatsapp/" + tenant.tenantId(), idsOnly);
        assertThat(fixed.json().path("integration").path("status").asString()).isEqualTo("CONNECTED");
    }

    @Test
    void phoneNumberBelongsToASingleBarbershopAndCanBeDisconnected() {
        RegisteredTenant a = registerTenant();
        RegisteredTenant b = registerTenant();
        ApiClient admin = superAdmin();
        MetaStub.Account account = connectWhatsApp(admin, a.tenantId());

        ApiClient.Response taken = admin.put("/api/admin/whatsapp/" + b.tenantId(), Map.of(
                "phoneNumberId", account.phoneNumberId(), "businessAccountId", account.businessAccountId(),
                "accessToken", account.token()));
        assertThat(taken.status()).isEqualTo(409);
        assertThat(taken.code()).isEqualTo("PHONE_NUMBER_IN_USE");

        ApiClient.Response disconnected = admin.delete("/api/admin/whatsapp/" + a.tenantId());
        assertThat(disconnected.status()).isEqualTo(200);
        assertThat(disconnected.json().path("integration").path("status").asString()).isEqualTo("NOT_CONFIGURED");
        assertThat(ownerJdbc().queryForObject("select access_token_encrypted is null and phone_number_id is null "
                + "from whatsapp_integrations where tenant_id = ?", Boolean.class, a.tenantId())).isTrue();

        // Depois de desconectado, o número pode ir para outra barbearia.
        ApiClient.Response moved = admin.put("/api/admin/whatsapp/" + b.tenantId(), Map.of(
                "phoneNumberId", account.phoneNumberId(), "businessAccountId", account.businessAccountId(),
                "accessToken", account.token()));
        assertThat(moved.json().path("integration").path("status").asString()).isEqualTo("CONNECTED");
    }

    @Test
    void onlyThePlatformConfiguresCredentials() {
        RegisteredTenant tenant = registerTenant();
        ApiClient.Response owner = tenant.owner().put("/api/admin/whatsapp/" + tenant.tenantId(), Map.of(
                "phoneNumberId", "123456", "businessAccountId", "654321", "accessToken", "EAA" + "x".repeat(30)));
        assertThat(owner.status()).isEqualTo(403);
        assertThat(tenant.owner().get("/api/admin/whatsapp").status()).isEqualTo(403);

        String barberEmail = unique("barbeiro") + "@teste.com";
        addMember(tenant.tenantId(), barberEmail, "BARBER");
        ApiClient barber = login(barberEmail, DEFAULT_PASSWORD);
        assertThat(barber.get("/api/whatsapp").status()).isEqualTo(403);
        assertThat(barber.get("/api/notifications").status()).isEqualTo(403);

        ApiClient admin = superAdmin();
        ApiClient.Response list = admin.get("/api/admin/whatsapp?q=" + tenant.slug());
        assertThat(list.status()).isEqualTo(200);
        assertThat(list.json().path(0).path("whatsappStatus").asString()).isEqualTo("NOT_CONFIGURED");
        assertThat(admin.get("/api/admin/whatsapp/" + UUID.randomUUID()).status()).isEqualTo(404);

        ApiClient.Response invalid = admin.put("/api/admin/whatsapp/" + tenant.tenantId(), Map.of(
                "phoneNumberId", "abc", "businessAccountId", "654321"));
        assertThat(invalid.status()).isEqualTo(400);
        ApiClient.Response noToken = admin.put("/api/admin/whatsapp/" + tenant.tenantId(), Map.of(
                "phoneNumberId", "123456", "businessAccountId", "654321"));
        assertThat(noToken.code()).isEqualTo("TOKEN_REQUIRED");
    }

    @Test
    void ownerConfiguresTemplateNamesAndChecksThemOnMeta() {
        RegisteredTenant tenant = registerTenant();
        connectWhatsApp(superAdmin(), tenant.tenantId());
        List<Map<String, Object>> templates = List.of(
                Map.of("purpose", "CONFIRMATION", "name", "confirmacao_horario", "language", "pt_BR"),
                Map.of("purpose", "REMINDER", "name", "appointment_reminder", "language", "pt_BR"),
                Map.of("purpose", "CANCELLATION", "name", "appointment_cancelled", "language", "pt_BR"),
                Map.of("purpose", "RESCHEDULE", "name", "appointment_rescheduled", "language", "pt_BR"));
        ApiClient.Response saved = tenant.owner().put("/api/whatsapp/templates", Map.of("templates", templates));
        assertThat(saved.status()).as("%s", saved.json()).isEqualTo(200);
        assertThat(saved.json().path(0).path("name").asString()).isEqualTo("confirmacao_horario");
        assertThat(saved.json().path(0).path("metaStatus").isNull()).isTrue();

        ApiClient.Response checked = tenant.owner().post("/api/whatsapp/templates/check", Map.of());
        assertThat(checked.status()).isEqualTo(200);
        assertThat(checked.json().path(0).path("metaStatus").asString()).isEqualTo("NOT_FOUND");
        assertThat(checked.json().path(1).path("metaStatus").asString()).isEqualTo("APPROVED");

        ApiClient.Response invalid = tenant.owner().put("/api/whatsapp/templates", Map.of("templates", List.of(
                Map.of("purpose", "CONFIRMATION", "name", "Com Espaço", "language", "pt_BR"))));
        assertThat(invalid.status()).isEqualTo(400);
    }

    // ------------------------------------------------------------------ webhooks

    @Test
    void webhookVerificationRequiresTheConfiguredToken() throws Exception {
        HttpResponse<String> ok = get("/api/webhooks/whatsapp?hub.mode=subscribe&hub.verify_token="
                + META_VERIFY_TOKEN + "&hub.challenge=1158201444");
        assertThat(ok.statusCode()).isEqualTo(200);
        assertThat(ok.body()).isEqualTo("1158201444");
        assertThat(get("/api/webhooks/whatsapp?hub.mode=subscribe&hub.verify_token=errado&hub.challenge=1")
                .statusCode()).isEqualTo(403);
        assertThat(get("/api/webhooks/whatsapp?hub.mode=subscribe&hub.verify_token=" + META_VERIFY_TOKEN
                + "&hub.challenge=%3Cscript%3E").statusCode()).isEqualTo(403);
    }

    @Test
    void webhookRejectsMissingOrInvalidSignature() throws Exception {
        String body = "{\"object\":\"whatsapp_business_account\",\"entry\":[]}";
        assertThat(postWebhook(body, null).statusCode()).isEqualTo(401);
        assertThat(postWebhook(body, "sha256=" + "0".repeat(64)).statusCode()).isEqualTo(401);
        assertThat(postWebhook(body, WebhookSignature.sign(body.getBytes(StandardCharsets.UTF_8), "outro"))
                .statusCode()).isEqualTo(401);
        assertThat(postWebhook(body, sign(body)).statusCode()).isEqualTo(200);
        // Número desconhecido: aceito (200) e ignorado, para a Meta não reenviar.
        String unknown = statusPayload("999999999", "wamid.NAOEXISTE", "delivered", 1765000000L);
        assertThat(postWebhook(unknown, sign(unknown)).statusCode()).isEqualTo(200);
    }

    @Test
    void inboundMessagesOnlyRecordTheTimeNotTheContent() throws Exception {
        RegisteredTenant tenant = registerTenant();
        MetaStub.Account account = connectWhatsApp(superAdmin(), tenant.tenantId());
        String body = """
                {"object":"whatsapp_business_account","entry":[{"id":"%s","changes":[{"field":"messages","value":{
                  "messaging_product":"whatsapp",
                  "metadata":{"display_phone_number":"551140000000","phone_number_id":"%s"},
                  "contacts":[{"profile":{"name":"Cliente"},"wa_id":"5511988887777"}],
                  "messages":[{"from":"5511988887777","id":"wamid.IN1","timestamp":"1765000000","type":"text",
                               "text":{"body":"Posso remarcar?"}}]}}]}]}
                """.formatted(account.businessAccountId(), account.phoneNumberId());
        assertThat(postWebhook(body, sign(body)).statusCode()).isEqualTo(200);
        Map<String, Object> row = ownerJdbc().queryForMap(
                "select * from whatsapp_conversations where tenant_id = ?", tenant.tenantId());
        assertThat(row.get("phone")).isEqualTo("5511988887777");
        assertThat(row.values().toString()).doesNotContain("Posso remarcar");
    }

    private HttpResponse<String> get(String path) throws Exception {
        return http.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + path)).GET().build(),
                HttpResponse.BodyHandlers.ofString());
    }

    protected HttpResponse<String> postWebhook(String body, String signature) throws Exception {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/webhooks/whatsapp"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8));
        if (signature != null) {
            request.header("X-Hub-Signature-256", signature);
        }
        return http.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    static String sign(String body) {
        return WebhookSignature.sign(body.getBytes(StandardCharsets.UTF_8), META_APP_SECRET);
    }

    static String statusPayload(String phoneNumberId, String wamid, String status, long timestamp) {
        return """
                {"object":"whatsapp_business_account","entry":[{"id":"1","changes":[{"field":"messages","value":{
                  "messaging_product":"whatsapp",
                  "metadata":{"display_phone_number":"551140000000","phone_number_id":"%s"},
                  "statuses":[{"id":"%s","status":"%s","timestamp":"%d","recipient_id":"5511999990000"}]}}]}]}
                """.formatted(phoneNumberId, wamid, status, timestamp);
    }
}
