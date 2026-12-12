package br.com.barberflow.customer;

import static org.assertj.core.api.Assertions.assertThat;

import br.com.barberflow.support.ApiClient;
import br.com.barberflow.support.IntegrationTest;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

class CustomerIntegrationTest extends IntegrationTest {

    @Test
    void createsSearchesAndUpdatesCustomers() {
        RegisteredTenant t = registerTenant();
        ApiClient.Response created = t.owner().post("/api/customers", body("  João da Silva ", "(21) 99876-5432", true));
        assertThat(created.status()).as("%s", created.json()).isEqualTo(201);
        JsonNode c = created.json();
        assertThat(c.path("name").asString()).isEqualTo("João da Silva");
        assertThat(c.path("phone").asString()).isEqualTo("5521998765432");
        assertThat(c.path("whatsappOptIn").asBoolean()).isTrue();
        assertThat(c.path("whatsappOptInSource").asString()).isEqualTo("STAFF");
        assertThat(c.path("whatsappOptInAt").isNull()).isFalse();
        t.owner().post("/api/customers", body("Maria Souza", "(21) 98765-1111", false));

        assertThat(t.owner().get("/api/customers?q=joão").json().path("items").size()).isEqualTo(1);
        assertThat(t.owner().get("/api/customers?q=SOUZA").json().path("items").get(0).path("name").asString())
                .isEqualTo("Maria Souza");
        assertThat(t.owner().get("/api/customers?q=99876-5432").json().path("items").get(0).path("name").asString())
                .isEqualTo("João da Silva");
        JsonNode page = t.owner().get("/api/customers?size=1").json();
        assertThat(page.path("total").asInt()).isEqualTo(2);
        assertThat(page.path("items").size()).isEqualTo(1);

        // Revogar o consentimento limpa data e origem.
        String id = c.path("id").asString();
        ApiClient.Response updated = t.owner().put("/api/customers/" + id, body("João da Silva", "21998765432", false));
        assertThat(updated.status()).isEqualTo(200);
        assertThat(updated.json().path("whatsappOptIn").asBoolean()).isFalse();
        assertThat(updated.json().path("whatsappOptInAt").isNull()).isTrue();
    }

    @Test
    void phoneIsUniquePerBarbershop() {
        RegisteredTenant a = registerTenant();
        RegisteredTenant b = registerTenant();
        assertThat(a.owner().post("/api/customers", body("Um", "(11) 97777-0000", false)).status()).isEqualTo(201);
        ApiClient.Response duplicate = a.owner().post("/api/customers", body("Outro", "11977770000", false));
        assertThat(duplicate.status()).isEqualTo(409);
        assertThat(duplicate.code()).isEqualTo("CUSTOMER_PHONE_TAKEN");
        // Outra barbearia pode ter o mesmo cliente.
        assertThat(b.owner().post("/api/customers", body("Um", "(11) 97777-0000", false)).status()).isEqualTo(201);
    }

    @Test
    void validatesInput() {
        RegisteredTenant t = registerTenant();
        assertThat(t.owner().post("/api/customers", body("Sem telefone", "123", false)).code()).isEqualTo("INVALID_PHONE");
        Map<String, Object> future = body("Futuro", "(11) 96666-0000", false);
        future.put("birthDate", "2999-01-01");
        assertThat(t.owner().post("/api/customers", future).status()).isEqualTo(400);
        Map<String, Object> email = body("Email", "(11) 96666-0001", false);
        email.put("email", "nao-e-email");
        assertThat(t.owner().post("/api/customers", email).status()).isEqualTo(400);
    }

    @Test
    void managerManagesCustomersAndBarberCannotList() {
        RegisteredTenant t = registerTenant();
        String manager = unique("gerente") + "@teste.com";
        String barber = unique("barbeiro") + "@teste.com";
        addMember(t.tenantId(), manager, "MANAGER");
        addMember(t.tenantId(), barber, "BARBER");
        assertThat(login(manager, DEFAULT_PASSWORD).post("/api/customers", body("Do gerente", "(11) 95555-0000", false))
                .status()).isEqualTo(201);
        ApiClient barberClient = login(barber, DEFAULT_PASSWORD);
        assertThat(barberClient.get("/api/customers").status()).isEqualTo(403);
        assertThat(barberClient.post("/api/customers", body("Do barbeiro", "(11) 95555-0001", false)).status()).isEqualTo(403);
    }

    private static Map<String, Object> body(String name, String phone, boolean optIn) {
        Map<String, Object> body = new HashMap<>();
        body.put("name", name);
        body.put("phone", phone);
        body.put("whatsappOptIn", optIn);
        return body;
    }
}
