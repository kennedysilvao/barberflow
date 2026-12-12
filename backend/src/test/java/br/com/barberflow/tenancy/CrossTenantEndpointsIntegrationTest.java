package br.com.barberflow.tenancy;

import static org.assertj.core.api.Assertions.assertThat;

import br.com.barberflow.support.ApiClient;
import br.com.barberflow.support.IntegrationTest;
import br.com.barberflow.support.TestImages;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Varredura de isolamento da Fase 2: o proprietário da barbearia A tenta ler,
 * alterar e remover cada recurso da barbearia B trocando os IDs na URL. Toda
 * tentativa deve terminar em 404 e os dados de B devem permanecer intactos.
 */
class CrossTenantEndpointsIntegrationTest extends IntegrationTest {

    private RegisteredTenant a;
    private RegisteredTenant b;
    private UUID barberB;
    private UUID serviceB;
    private String timeOffB;
    private String invitationB;
    private String photoUrlB;
    private UUID customerB;
    private UUID appointmentB;

    @BeforeEach
    void setUp() {
        a = registerTenant();
        b = registerTenant();
        barberB = createBarber(b.owner(), "Barbeiro de B");
        serviceB = createService(b.owner(), "Serviço de B", List.of(barberB));
        LocalDate day = LocalDate.now(ZoneOffset.UTC).plusDays(7);
        timeOffB = b.owner().post("/api/barbers/" + barberB + "/time-off",
                Map.of("startsAt", day + "T09:00", "endsAt", day + "T18:00")).json().path("id").asString();
        invitationB = b.owner().post("/api/team/invitations", Map.of("fullName", "Convidado de B",
                "email", unique("conv-b") + "@teste.com", "role", "BARBER")).json().path("id").asString();
        photoUrlB = b.owner().putFile("/api/barbers/" + barberB + "/photo", "f.png", "image/png",
                TestImages.png(32, 32, false)).json().path("photoUrl").asString();
        customerB = createCustomer(b.owner(), "Cliente de B");
        appointmentB = UUID.randomUUID();
        java.time.Instant start = day.plusDays(1).atTime(12, 0).toInstant(ZoneOffset.UTC);
        ownerJdbc().update("""
                insert into appointments (id, tenant_id, customer_id, barber_id, service_id, starts_at, ends_at,
                    service_name, price_cents, duration_minutes, status, source)
                values (?, ?, ?, ?, ?, ?, ?, 'Serviço de B', 4500, 30, 'CONFIRMED', 'STAFF')""",
                appointmentB, b.tenantId(), customerB, barberB, serviceB, java.sql.Timestamp.from(start),
                java.sql.Timestamp.from(start.plusSeconds(1800)));
    }

    @Test
    void readsReturnNotFound() {
        ApiClient attacker = a.owner();
        assertNotFound(attacker.get("/api/barbers/" + barberB));
        assertNotFound(attacker.get("/api/barbers/" + barberB + "/schedule"));
        assertNotFound(attacker.get("/api/barbers/" + barberB + "/time-off"));
        assertNotFound(attacker.get("/api/barbers/" + barberB + "/services"));
        assertNotFound(attacker.get("/api/services/" + serviceB));
        assertNotFound(attacker.get("/api/team/" + b.ownerMembershipId()));
        assertThat(attacker.getBytes(photoUrlB).status()).isEqualTo(404);
        assertNotFound(attacker.get("/api/customers/" + customerB));
        assertNotFound(attacker.get("/api/customers/" + customerB + "/appointments"));
        assertNotFound(attacker.get("/api/appointments/" + appointmentB));
    }

    @Test
    void listsNeverIncludeOtherTenantsData() {
        ApiClient attacker = a.owner();
        assertThat(attacker.get("/api/barbers").json().size()).isZero();
        assertThat(attacker.get("/api/services").json().size()).isZero();
        assertThat(attacker.get("/api/team/invitations").json().size()).isZero();
        assertThat(attacker.get("/api/business-hours").json().path("days").size()).isZero();
        assertThat(attacker.get("/api/customers").json().path("total").asInt()).isZero();
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        assertThat(attacker.get("/api/appointments?from=" + today + "&to=" + today.plusDays(30)).json().size()).isZero();
    }

    @Test
    void writesReturnNotFoundAndChangeNothing() {
        ApiClient attacker = a.owner();
        assertNotFound(attacker.put("/api/barbers/" + barberB, Map.of("name", "Invadido", "phone", "11988887777")));
        assertNotFound(attacker.put("/api/barbers/" + barberB + "/status", Map.of("status", "INACTIVE")));
        assertNotFound(attacker.putFile("/api/barbers/" + barberB + "/photo", "f.png", "image/png",
                TestImages.png(16, 16, false)));
        assertNotFound(attacker.delete("/api/barbers/" + barberB + "/photo"));
        assertNotFound(attacker.put("/api/barbers/" + barberB + "/schedule", Map.of("days", List.of())));
        assertNotFound(attacker.put("/api/barbers/" + barberB + "/services", Map.of("serviceIds", List.of())));
        assertNotFound(attacker.post("/api/barbers/" + barberB + "/time-off",
                Map.of("startsAt", "2030-01-01T09:00", "endsAt", "2030-01-01T10:00")));
        assertNotFound(attacker.delete("/api/barbers/" + barberB + "/time-off/" + timeOffB));
        assertNotFound(attacker.put("/api/services/" + serviceB, Map.of("name", "Invadido", "priceCents", 1,
                "durationMinutes", 5, "barberIds", List.of())));
        assertNotFound(attacker.put("/api/services/" + serviceB + "/status", Map.of("status", "INACTIVE")));
        assertNotFound(attacker.put("/api/team/" + b.ownerMembershipId(), Map.of("role", "BARBER", "status", "DISABLED")));
        assertNotFound(attacker.post("/api/team/invitations/" + invitationB + "/resend", null));
        assertNotFound(attacker.delete("/api/team/invitations/" + invitationB));
        assertNotFound(attacker.put("/api/customers/" + customerB, Map.of("name", "Invadido", "phone", "11977776666")));
        assertNotFound(attacker.post("/api/appointments/" + appointmentB + "/status", Map.of("status", "CANCELLED")));
        assertNotFound(attacker.put("/api/appointments/" + appointmentB, Map.of("serviceId", serviceB.toString(),
                "barberId", barberB.toString(), "date", "2030-01-01", "time", "10:00")));

        ApiClient owner = b.owner();
        assertThat(owner.get("/api/barbers/" + barberB).json().path("name").asString()).isEqualTo("Barbeiro de B");
        assertThat(owner.get("/api/barbers/" + barberB).json().path("status").asString()).isEqualTo("ACTIVE");
        assertThat(owner.get("/api/barbers/" + barberB).json().path("photoUrl").asString()).isEqualTo(photoUrlB);
        assertThat(owner.get("/api/barbers/" + barberB + "/services").json().path("serviceIds").size()).isEqualTo(1);
        assertThat(owner.get("/api/barbers/" + barberB + "/time-off").json().size()).isEqualTo(1);
        assertThat(owner.get("/api/services/" + serviceB).json().path("name").asString()).isEqualTo("Serviço de B");
        assertThat(owner.get("/api/team/invitations").json().size()).isEqualTo(1);
        assertThat(owner.get("/api/me").status()).isEqualTo(200);
        assertThat(owner.get("/api/customers/" + customerB).json().path("name").asString()).isEqualTo("Cliente de B");
        assertThat(owner.get("/api/appointments/" + appointmentB).json().path("appointment").path("status").asString())
                .isEqualTo("CONFIRMED");
    }

    @Test
    void otherTenantsIdsCannotBeReferencedInPayloads() {
        ApiClient attacker = a.owner();
        UUID ownBarber = createBarber(attacker, "Barbeiro de A");

        ApiClient.Response service = attacker.post("/api/services", Map.of("name", "Corte", "priceCents", 100,
                "durationMinutes", 30, "barberIds", List.of(barberB)));
        assertThat(service.status()).isEqualTo(422);
        ApiClient.Response link = attacker.put("/api/barbers/" + ownBarber + "/services",
                Map.of("serviceIds", List.of(serviceB)));
        assertThat(link.status()).isEqualTo(422);
        ApiClient.Response invite = attacker.post("/api/team/invitations", Map.of("fullName", "X",
                "email", unique("x") + "@teste.com", "role", "BARBER", "barberId", barberB.toString()));
        assertThat(invite.status()).isEqualTo(404);

        UUID ownCustomer = createCustomer(attacker, "Cliente de A");
        Map<String, Object> booking = new java.util.HashMap<>();
        booking.put("customerId", customerB);
        booking.put("serviceId", serviceB);
        booking.put("date", LocalDate.now(ZoneOffset.UTC).plusDays(3).toString());
        booking.put("time", "10:00");
        assertThat(attacker.post("/api/appointments", booking).status()).isEqualTo(404);
        booking.put("customerId", ownCustomer);
        assertThat(attacker.post("/api/appointments", booking).code()).isEqualTo("INVALID_SERVICE");
        assertThat(attacker.get("/api/appointments/availability?serviceId=" + serviceB + "&date="
                + LocalDate.now(ZoneOffset.UTC).plusDays(3)).code()).isEqualTo("INVALID_SERVICE");
    }

    private static void assertNotFound(ApiClient.Response res) {
        assertThat(res.status()).as("%s", res.json()).isEqualTo(404);
    }
}
