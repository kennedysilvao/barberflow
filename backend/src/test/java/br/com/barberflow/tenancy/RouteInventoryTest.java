package br.com.barberflow.tenancy;

import static org.assertj.core.api.Assertions.assertThat;

import br.com.barberflow.support.ApiClient;
import br.com.barberflow.support.IntegrationTest;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

/**
 * Revisão multi-tenant automatizada (Fase 7): toda rota da API precisa estar
 * classificada aqui. Uma rota nova sem classificação faz o teste falhar, obrigando
 * a decidir de onde vem o tenant e onde está o teste de isolamento.
 *
 * <ul>
 *   <li>{@code PUBLIC}: sem login; o tenant vem do slug, do token do link ou da
 *       assinatura do webhook, nunca de um ID enviado pelo cliente.</li>
 *   <li>{@code PLATFORM}: área do SUPER_ADMIN ({@code /api/admin/**}).</li>
 *   <li>{@code SESSION}: dados da barbearia da sessão, sem ID de recurso na URL.</li>
 *   <li>{@code CROSS_TENANT}: recebe ID de recurso; o valor indica a classe que
 *       prova que o ID de outra barbearia dá 404.</li>
 * </ul>
 */
class RouteInventoryTest extends IntegrationTest {

    private static final String CROSS = "CrossTenantEndpointsIntegrationTest";

    private static final Map<String, String> ROUTES = new TreeMap<>(Map.ofEntries(
            // ---- públicas
            Map.entry("GET /api/auth/csrf", "PUBLIC"),
            Map.entry("POST /api/auth/login", "PUBLIC"),
            Map.entry("POST /api/auth/register", "PUBLIC"),
            Map.entry("POST /api/auth/password/forgot", "PUBLIC"),
            Map.entry("POST /api/auth/password/reset", "PUBLIC"),
            Map.entry("POST /api/auth/invitations/preview", "PUBLIC"),
            Map.entry("POST /api/auth/invitations/accept", "PUBLIC"),
            Map.entry("GET /api/public/barbershops/{slug}", "PUBLIC"),
            Map.entry("GET /api/public/barbershops/{slug}/availability", "PUBLIC"),
            Map.entry("GET /api/public/barbershops/{slug}/media/{id}", "PUBLIC"),
            Map.entry("POST /api/public/barbershops/{slug}/appointments", "PUBLIC"),
            Map.entry("POST /api/public/appointments/lookup", "PUBLIC"),
            Map.entry("POST /api/public/appointments/cancel", "PUBLIC"),
            Map.entry("POST /api/public/appointments/data-deletion", "PUBLIC"),
            Map.entry("GET /api/webhooks/whatsapp", "PUBLIC"),
            Map.entry("POST /api/webhooks/whatsapp", "PUBLIC"),
            // ---- plataforma
            Map.entry("GET /api/admin/overview", "PLATFORM"),
            Map.entry("GET /api/admin/tenants", "PLATFORM"),
            Map.entry("POST /api/admin/tenants", "PLATFORM"),
            Map.entry("GET /api/admin/tenants/{id}", "PLATFORM"),
            Map.entry("PUT /api/admin/tenants/{id}", "PLATFORM"),
            Map.entry("POST /api/admin/tenants/{id}/activate", "PLATFORM"),
            Map.entry("POST /api/admin/tenants/{id}/block", "PLATFORM"),
            Map.entry("POST /api/admin/tenants/{id}/owner-access", "PLATFORM"),
            Map.entry("PUT /api/admin/tenants/{id}/subscription", "PLATFORM"),
            Map.entry("GET /api/admin/tenants/{id}/users", "PLATFORM"),
            Map.entry("GET /api/admin/plans", "PLATFORM"),
            Map.entry("POST /api/admin/plans", "PLATFORM"),
            Map.entry("PUT /api/admin/plans/{id}", "PLATFORM"),
            Map.entry("POST /api/admin/plans/{id}/default", "PLATFORM"),
            Map.entry("GET /api/admin/whatsapp", "PLATFORM"),
            Map.entry("GET /api/admin/whatsapp/{tenantId}", "PLATFORM"),
            Map.entry("PUT /api/admin/whatsapp/{tenantId}", "PLATFORM"),
            Map.entry("DELETE /api/admin/whatsapp/{tenantId}", "PLATFORM"),
            Map.entry("POST /api/admin/whatsapp/{tenantId}/validate", "PLATFORM"),
            // ---- barbearia da sessão (sem ID na URL)
            Map.entry("GET /api/me", "SESSION"),
            Map.entry("POST /api/auth/password/change", "SESSION"),
            Map.entry("GET /api/tenant", "SESSION"),
            Map.entry("PUT /api/tenant", "SESSION"),
            Map.entry("PUT /api/tenant/logo", "SESSION"),
            Map.entry("DELETE /api/tenant/logo", "SESSION"),
            Map.entry("GET /api/tenant/settings", "SESSION"),
            Map.entry("PUT /api/tenant/settings", "SESSION"),
            Map.entry("GET /api/plan", "SESSION"),
            Map.entry("GET /api/business-hours", "SESSION"),
            Map.entry("PUT /api/business-hours", "SESSION"),
            Map.entry("GET /api/barbers", "SESSION"),
            Map.entry("POST /api/barbers", "SESSION"),
            Map.entry("GET /api/services", "SESSION"),
            Map.entry("POST /api/services", "SESSION"),
            Map.entry("GET /api/team", "SESSION"),
            Map.entry("GET /api/team/invitations", "SESSION"),
            Map.entry("POST /api/team/invitations", "SESSION"),
            Map.entry("GET /api/customers", "SESSION"),
            Map.entry("POST /api/customers", "SESSION"),
            Map.entry("GET /api/appointments", "SESSION"),
            Map.entry("POST /api/appointments", "SESSION"),
            Map.entry("GET /api/appointments/availability", "SESSION"),
            Map.entry("GET /api/dashboard", "SESSION"),
            Map.entry("GET /api/dashboard/report", "SESSION"),
            Map.entry("GET /api/notifications", "SESSION"),
            Map.entry("GET /api/notifications/preferences", "SESSION"),
            Map.entry("PUT /api/notifications/preferences", "SESSION"),
            Map.entry("GET /api/whatsapp", "SESSION"),
            Map.entry("GET /api/whatsapp/templates", "SESSION"),
            Map.entry("PUT /api/whatsapp/templates", "SESSION"),
            Map.entry("POST /api/whatsapp/templates/check", "SESSION"),
            Map.entry("GET /api/privacy/requests", "SESSION"),
            // ---- ID de recurso na URL: teste de outra barbearia -> 404
            Map.entry("GET /api/barbers/{id}", CROSS),
            Map.entry("PUT /api/barbers/{id}", CROSS),
            Map.entry("PUT /api/barbers/{id}/status", CROSS),
            Map.entry("PUT /api/barbers/{id}/photo", CROSS),
            Map.entry("DELETE /api/barbers/{id}/photo", CROSS),
            Map.entry("GET /api/barbers/{barberId}/schedule", CROSS),
            Map.entry("PUT /api/barbers/{barberId}/schedule", CROSS),
            Map.entry("GET /api/barbers/{barberId}/services", CROSS),
            Map.entry("PUT /api/barbers/{barberId}/services", CROSS),
            Map.entry("GET /api/barbers/{barberId}/time-off", CROSS),
            Map.entry("POST /api/barbers/{barberId}/time-off", CROSS),
            Map.entry("DELETE /api/barbers/{barberId}/time-off/{timeOffId}", CROSS),
            Map.entry("GET /api/media/{id}", CROSS),
            Map.entry("GET /api/services/{id}", CROSS),
            Map.entry("PUT /api/services/{id}", CROSS),
            Map.entry("PUT /api/services/{id}/status", CROSS),
            Map.entry("GET /api/team/{id}", CROSS),
            Map.entry("PUT /api/team/{id}", CROSS),
            Map.entry("POST /api/team/invitations/{id}/resend", CROSS),
            Map.entry("DELETE /api/team/invitations/{id}", CROSS),
            Map.entry("GET /api/customers/{id}", CROSS),
            Map.entry("PUT /api/customers/{id}", CROSS),
            Map.entry("GET /api/customers/{customerId}/appointments", CROSS),
            Map.entry("GET /api/appointments/{id}", CROSS),
            Map.entry("PUT /api/appointments/{id}", CROSS),
            Map.entry("POST /api/appointments/{id}/status", CROSS),
            Map.entry("POST /api/privacy/customers/{customerId}/anonymize", "PrivacyIntegrationTest"),
            Map.entry("POST /api/privacy/requests/{id}/reject", "PrivacyIntegrationTest")));

    @Autowired
    @Qualifier("requestMappingHandlerMapping")
    private RequestMappingHandlerMapping mappings;

    @Test
    void everyRouteIsClassified() {
        TreeSet<String> actual = new TreeSet<>();
        mappings.getHandlerMethods().forEach((info, method) -> info.getPathPatternsCondition().getPatternValues()
                .forEach(path -> info.getMethodsCondition().getMethods()
                        .forEach(m -> actual.add(m + " " + path))));
        assertThat(actual).as("rotas sem classificação (ou classificadas e removidas)")
                .containsExactlyInAnyOrderElementsOf(ROUTES.keySet());
        // Rota de barbearia com ID na URL precisa apontar para um teste de isolamento.
        ROUTES.forEach((route, kind) -> {
            if (route.contains("{") && !kind.equals("PUBLIC") && !kind.equals("PLATFORM")) {
                assertThat(kind).as(route).endsWith("IntegrationTest");
            }
        });
    }

    @Test
    void onlyPublicRoutesAnswerWithoutASession() {
        ApiClient anonymous = newClient();
        anonymous.get("/api/auth/csrf");
        ROUTES.forEach((route, kind) -> {
            if (!kind.equals("PUBLIC")) {
                assertThat(call(anonymous, route).status()).as(route).isEqualTo(401);
            }
        });
    }

    @Test
    void barbershopUsersNeverReachThePlatformArea() {
        ApiClient owner = registerTenant().owner();
        ROUTES.forEach((route, kind) -> {
            if (kind.equals("PLATFORM")) {
                assertThat(call(owner, route).status()).as(route).isEqualTo(403);
            }
        });
    }

    private static ApiClient.Response call(ApiClient client, String route) {
        String method = route.substring(0, route.indexOf(' '));
        String path = route.substring(route.indexOf(' ') + 1).replaceAll("\\{[^}]+}", UUID.randomUUID().toString());
        return switch (method) {
            case "GET" -> client.get(path);
            case "POST" -> client.post(path, Map.of());
            case "PUT" -> client.put(path, Map.of());
            case "DELETE" -> client.delete(path);
            default -> throw new IllegalArgumentException(route);
        };
    }
}
