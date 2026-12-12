package br.com.barberflow.catalog;

import static org.assertj.core.api.Assertions.assertThat;

import br.com.barberflow.support.ApiClient;
import br.com.barberflow.support.IntegrationTest;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ServiceIntegrationTest extends IntegrationTest {

    private static Map<String, Object> body(String name, int price, int duration, Set<UUID> barbers) {
        return Map.of("name", name, "description", "Descrição", "priceCents", price,
                "durationMinutes", duration, "barberIds", barbers);
    }

    @Test
    void createsAndUpdatesServiceWithItsBarbers() {
        RegisteredTenant t = registerTenant();
        UUID b1 = createBarber(t.owner(), "Barbeiro 1");
        UUID b2 = createBarber(t.owner(), "Barbeiro 2");

        ApiClient.Response created = t.owner().post("/api/services", body("Corte masculino", 4500, 30, Set.of(b1)));
        assertThat(created.status()).isEqualTo(201);
        assertThat(created.json().path("priceCents").asInt()).isEqualTo(4500);
        assertThat(created.json().path("barberIds").toString()).contains(b1.toString());
        String id = created.json().path("id").asString();

        ApiClient.Response updated = t.owner().put("/api/services/" + id, body("Corte masculino", 5000, 40, Set.of(b2)));
        assertThat(updated.status()).isEqualTo(200);
        assertThat(updated.json().path("priceCents").asInt()).isEqualTo(5000);
        assertThat(updated.json().path("durationMinutes").asInt()).isEqualTo(40);
        assertThat(updated.json().path("barberIds").toString()).contains(b2.toString()).doesNotContain(b1.toString());

        assertThat(t.owner().get("/api/barbers/" + b2 + "/services").json().path("serviceIds").toString()).contains(id);
        assertThat(t.owner().get("/api/barbers/" + b1 + "/services").json().path("serviceIds").size()).isZero();

        ApiClient.Response inactive = t.owner().put("/api/services/" + id + "/status", Map.of("status", "INACTIVE"));
        assertThat(inactive.json().path("status").asString()).isEqualTo("INACTIVE");
    }

    @Test
    void serviceNamesAreUniquePerTenantIgnoringCase() {
        RegisteredTenant a = registerTenant();
        RegisteredTenant b = registerTenant();
        assertThat(a.owner().post("/api/services", body("Barba", 3000, 20, Set.of())).status()).isEqualTo(201);

        ApiClient.Response duplicate = a.owner().post("/api/services", body("BARBA", 3000, 20, Set.of()));
        assertThat(duplicate.status()).isEqualTo(409);
        assertThat(duplicate.code()).isEqualTo("SERVICE_NAME_TAKEN");

        assertThat(b.owner().post("/api/services", body("Barba", 3000, 20, Set.of())).status())
                .as("outra barbearia pode usar o mesmo nome").isEqualTo(201);
    }

    @Test
    void validatesPriceAndDuration() {
        RegisteredTenant t = registerTenant();
        assertThat(t.owner().post("/api/services", body("Negativo", -1, 30, Set.of())).status()).isEqualTo(400);
        ApiClient.Response odd = t.owner().post("/api/services", body("Quebrado", 1000, 32, Set.of()));
        assertThat(odd.status()).isEqualTo(422);
        assertThat(odd.code()).isEqualTo("INVALID_DURATION");
    }

    @Test
    void rejectsBarbersAndServicesFromAnotherTenant() {
        RegisteredTenant a = registerTenant();
        RegisteredTenant b = registerTenant();
        UUID foreignBarber = createBarber(b.owner(), "De B");
        UUID foreignService = createService(b.owner(), "Serviço de B", List.of());
        UUID ownBarber = createBarber(a.owner(), "De A");

        ApiClient.Response res = a.owner().post("/api/services", body("Corte", 4000, 30, Set.of(foreignBarber)));
        assertThat(res.status()).isEqualTo(422);
        assertThat(res.code()).isEqualTo("INVALID_BARBER");
        assertThat(a.owner().get("/api/services").json().size()).as("nada foi gravado").isZero();

        ApiClient.Response link = a.owner().put("/api/barbers/" + ownBarber + "/services",
                Map.of("serviceIds", List.of(foreignService)));
        assertThat(link.status()).isEqualTo(422);
        assertThat(link.code()).isEqualTo("INVALID_SERVICE");
    }

    @Test
    void managerCanReadButNotManageServices() {
        RegisteredTenant t = registerTenant();
        String email = unique("gerente") + "@teste.com";
        addMember(t.tenantId(), email, "MANAGER");
        ApiClient manager = login(email, DEFAULT_PASSWORD);

        assertThat(manager.get("/api/services").status()).isEqualTo(200);
        assertThat(manager.post("/api/services", body("Corte", 4000, 30, Set.of())).status()).isEqualTo(403);
    }
}
