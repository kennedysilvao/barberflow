package br.com.barberflow.dashboard;

import static org.assertj.core.api.Assertions.assertThat;

import br.com.barberflow.support.ApiClient;
import br.com.barberflow.support.IntegrationTest;
import br.com.barberflow.support.Settings;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

class DashboardIntegrationTest extends IntegrationTest {

    /** Período fixo no passado, longe do "agora", para não depender da hora do teste. */
    private static final LocalDate DAY1 = LocalDate.now(SAO_PAULO).minusDays(40);
    private static final LocalDate DAY2 = DAY1.plusDays(1);

    @Test
    void periodIndicatorsUseCompletedAppointmentsAndTheRegisteredPrice() {
        Scenario s = scenario();

        JsonNode d = s.shop.owner().get(range(DAY1, DAY2)).json();
        assertThat(d.path("revenueVisible").asBoolean()).isTrue();
        assertThat(d.path("timezone").asString()).isEqualTo("America/Sao_Paulo");

        JsonNode t = d.path("totals");
        assertThat(t.path("total").asInt()).isEqualTo(7);
        assertThat(t.path("completed").asInt()).isEqualTo(4);
        assertThat(t.path("cancelled").asInt()).isEqualTo(2);
        assertThat(t.path("cancelledByCustomer").asInt()).isEqualTo(1);
        assertThat(t.path("cancelledByStaff").asInt()).isEqualTo(1);
        assertThat(t.path("noShow").asInt()).isEqualTo(1);
        assertThat(t.path("online").asInt()).isEqualTo(1);
        assertThat(t.path("staff").asInt()).isEqualTo(6);
        // 4500 + 3000 + 5000 (preço registrado, não o atual) + 4500; cancelado e não compareceu não contam.
        assertThat(t.path("revenueCents").asLong()).isEqualTo(17000);
        assertThat(t.path("averageTicketCents").asLong()).isEqualTo(4250);

        // 23:30 em São Paulo já é o dia seguinte em UTC: precisa cair no DAY2.
        JsonNode daily = d.path("daily");
        assertThat(daily.size()).isEqualTo(2);
        assertThat(daily.get(0).path("date").asString()).isEqualTo(DAY1.toString());
        assertThat(daily.get(0).path("total").asInt()).isEqualTo(3);
        assertThat(daily.get(0).path("revenueCents").asLong()).isEqualTo(7500);
        assertThat(daily.get(1).path("total").asInt()).isEqualTo(4);
        assertThat(daily.get(1).path("completed").asInt()).isEqualTo(2);
        assertThat(daily.get(1).path("cancelled").asInt()).isEqualTo(2);
        assertThat(daily.get(1).path("revenueCents").asLong()).isEqualTo(9500);

        JsonNode services = d.path("services");
        assertThat(services.size()).isEqualTo(2);
        assertThat(services.get(0).path("name").asString()).isEqualTo("Corte");
        assertThat(services.get(0).path("booked").asInt()).isEqualTo(4);
        assertThat(services.get(0).path("completed").asInt()).isEqualTo(3);
        assertThat(services.get(0).path("revenueCents").asLong()).isEqualTo(14000);
        assertThat(services.get(1).path("name").asString()).isEqualTo("Barba");
        assertThat(services.get(1).path("revenueCents").asLong()).isEqualTo(3000);

        JsonNode barbers = d.path("barbers");
        assertThat(barbers.size()).isEqualTo(2);
        JsonNode ana = barbers.get(0);
        assertThat(ana.path("name").asString()).isEqualTo("Ana");
        assertThat(ana.path("booked").asInt()).isEqualTo(3);
        assertThat(ana.path("completed").asInt()).isEqualTo(3);
        assertThat(ana.path("cancelled").asInt()).isEqualTo(1);
        assertThat(ana.path("revenueCents").asLong()).isEqualTo(12000);
        JsonNode bruno = barbers.get(1);
        assertThat(bruno.path("booked").asInt()).isEqualTo(2);
        assertThat(bruno.path("noShow").asInt()).isEqualTo(1);
        assertThat(bruno.path("revenueCents").asLong()).isEqualTo(5000);

        // Um dia só: o agendamento fora do período e os da outra barbearia não entram.
        JsonNode only1 = s.shop.owner().get(range(DAY1, DAY1)).json().path("totals");
        assertThat(only1.path("total").asInt()).isEqualTo(3);
    }

    @Test
    void otherBarbershopsDataNeverEntersTheIndicators() {
        Scenario s = scenario();
        JsonNode other = s.other.owner().get(range(DAY1, DAY2)).json();
        assertThat(other.path("totals").path("total").asInt()).isEqualTo(1);
        assertThat(other.path("totals").path("revenueCents").asLong()).isEqualTo(99900);
        assertThat(other.path("barbers").values().stream().map(n -> n.path("name").asString()).toList())
                .containsExactly("Ana", "Bruno");
        assertThat(other.path("services").size()).isEqualTo(1);
    }

    @Test
    void snapshotCountsTodayTheWeekAndUpcomingOpenAppointments() {
        Shop shop = openShop();
        UUID customer = createCustomer(shop.owner(), "Cliente Hoje");
        LocalDate today = LocalDate.now(SAO_PAULO);
        insert(shop.tenant().tenantId(), customer, shop.barberA(), shop.serviceId(), "Corte", 4500,
                today.atTime(0, 1), "CONFIRMED", "STAFF", null);
        insert(shop.tenant().tenantId(), customer, shop.barberB(), shop.serviceId(), "Corte", 4500,
                today.atTime(0, 1), "CANCELLED", "STAFF", "CUSTOMER");
        insert(shop.tenant().tenantId(), customer, shop.barberA(), shop.serviceId(), "Corte", 4500,
                today.plusDays(10).atTime(10, 0), "CONFIRMED", "STAFF", null);
        insert(shop.tenant().tenantId(), customer, shop.barberA(), shop.serviceId(), "Corte", 4500,
                today.plusDays(11).atTime(10, 0), "PENDING", "ONLINE", null);
        insert(shop.tenant().tenantId(), customer, shop.barberA(), shop.serviceId(), "Corte", 4500,
                today.plusDays(12).atTime(10, 0), "CANCELLED", "STAFF", "STAFF");

        JsonNode snap = shop.owner().get(range(today, today)).json().path("snapshot");
        assertThat(snap.path("today").asString()).isEqualTo(today.toString());
        assertThat(snap.path("todayCount").asInt()).isEqualTo(1);
        assertThat(snap.path("weekCount").asInt()).isEqualTo(1);
        assertThat(LocalDate.parse(snap.path("weekStart").asString()).getDayOfWeek())
                .isEqualTo(java.time.DayOfWeek.MONDAY);
        assertThat(snap.path("upcomingCount").asLong()).isEqualTo(2);
    }

    @Test
    void managerSeesRevenueOnlyWhenTheOwnerAllowsAndBarbersHaveNoAccess() {
        Scenario s = scenario();
        String managerEmail = unique("gerente") + "@teste.com";
        addMember(s.shop.tenant().tenantId(), managerEmail, "MANAGER");
        ApiClient manager = login(managerEmail, DEFAULT_PASSWORD);
        String barberEmail = unique("barbeiro") + "@teste.com";
        addMember(s.shop.tenant().tenantId(), barberEmail, "BARBER");
        ApiClient barber = login(barberEmail, DEFAULT_PASSWORD);

        JsonNode hidden = manager.get(range(DAY1, DAY2)).json();
        assertThat(hidden.path("revenueVisible").asBoolean()).isFalse();
        assertThat(hidden.path("totals").path("completed").asInt()).isEqualTo(4);
        assertThat(hidden.path("totals").path("revenueCents").isNull()).isTrue();
        assertThat(hidden.path("totals").path("averageTicketCents").isNull()).isTrue();
        assertThat(hidden.path("daily").get(0).path("revenueCents").isNull()).isTrue();
        assertThat(hidden.path("services").get(0).path("revenueCents").isNull()).isTrue();
        assertThat(hidden.path("barbers").get(0).path("revenueCents").isNull()).isTrue();
        String csv = csv(manager, "APPOINTMENTS", DAY1, DAY2);
        assertThat(csv).doesNotContain("Valor").doesNotContain("45,00");
        assertThat(permissions(manager)).contains("DASHBOARD_VIEW").doesNotContain("REVENUE_VIEW");

        assertThat(s.shop.owner().put("/api/tenant/settings", Settings.body(true, true)).status()).isEqualTo(200);
        assertThat(s.shop.owner().get("/api/tenant/settings").json().path("managerCanViewRevenue").asBoolean())
                .isTrue();
        assertThat(permissions(manager)).contains("REVENUE_VIEW");
        JsonNode visible = manager.get(range(DAY1, DAY2)).json();
        assertThat(visible.path("revenueVisible").asBoolean()).isTrue();
        assertThat(visible.path("totals").path("revenueCents").asLong()).isEqualTo(17000);

        assertThat(barber.get(range(DAY1, DAY2)).status()).isEqualTo(403);
        assertThat(barber.getBytes("/api/dashboard/report?type=APPOINTMENTS&from=" + DAY1 + "&to=" + DAY2).status())
                .isEqualTo(403);
        assertThat(newClient().get(range(DAY1, DAY2)).status()).isEqualTo(401);
    }

    @Test
    void periodIsValidated() {
        Shop shop = openShop();
        LocalDate today = LocalDate.now(SAO_PAULO);
        ApiClient.Response reversed = shop.owner().get(range(today, today.minusDays(1)));
        assertThat(reversed.status()).isEqualTo(422);
        assertThat(reversed.code()).isEqualTo("INVALID_PERIOD");
        assertThat(shop.owner().get(range(today.minusDays(366), today)).code()).isEqualTo("INVALID_PERIOD");
        assertThat(shop.owner().get(range(today.minusDays(365), today)).status()).isEqualTo(200);
        assertThat(shop.owner().get("/api/dashboard?from=" + today).status()).isEqualTo(400);
        assertThat(shop.owner().get("/api/dashboard?from=amanha&to=" + today).status()).isEqualTo(400);
        assertThat(shop.owner().getBytes("/api/dashboard/report?type=TUDO&from=" + today + "&to=" + today).status())
                .isEqualTo(400);
    }

    @Test
    void reportsExportCsvForSpreadsheetsAndAreAudited() {
        Scenario s = scenario();
        ApiClient.BinaryResponse res = s.shop.owner().getBytes(
                "/api/dashboard/report?type=APPOINTMENTS&from=" + DAY1 + "&to=" + DAY2);
        assertThat(res.status()).isEqualTo(200);
        assertThat(res.headers().firstValue("Content-Type").orElse("")).startsWith("text/csv");
        assertThat(res.headers().firstValue("Content-Disposition").orElse(""))
                .contains("attachment").contains("barberflow-appointments-" + DAY1 + "-a-" + DAY2 + ".csv");
        assertThat(res.headers().firstValue("Cache-Control").orElse("")).contains("no-store");

        String csv = new String(res.body(), StandardCharsets.UTF_8);
        assertThat(csv).startsWith("﻿Data;Hora;Cliente;Barbeiro;Serviço;Status;Cancelado por;Origem;Valor (R$)\r\n");
        List<String> lines = csv.lines().toList();
        assertThat(lines).hasSize(8);
        assertThat(lines.get(1)).isEqualTo(String.format("%s;10:00;Cliente Dashboard;Ana;Corte;Concluído;;Painel;45,00",
                DAY1.format(java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy"))));
        assertThat(csv).contains(";Cancelado;Cliente;").contains(";Não compareceu;").contains(";Online;")
                .contains(";23:30;").contains(";50,00");
        // Nome que parece fórmula vira texto.
        assertThat(csv).contains(";\"'=HYPERLINK(\"\"x\"\") Silva\";").doesNotContain(";=HYPERLINK");

        String barbers = csv(s.shop.owner(), "BARBERS", DAY1, DAY2);
        assertThat(barbers).contains("Barbeiro;Agendamentos;Concluídos;Cancelados;Não compareceu;Faturamento estimado (R$)")
                .contains("Ana;3;3;1;0;120,00").contains("Bruno;2;1;1;1;50,00");
        String services = csv(s.shop.owner(), "SERVICES", DAY1, DAY2);
        assertThat(services).contains("Corte;4;3;140,00").contains("Barba;1;1;30,00");

        Integer audited = ownerJdbc().queryForObject(
                "select count(*) from audit_logs where tenant_id = ? and action = 'REPORT_EXPORTED'",
                Integer.class, s.shop.tenant().tenantId());
        assertThat(audited).isEqualTo(3);
    }

    // ------------------------------------------------------------------ cenário

    private record Scenario(Shop shop, RegisteredTenant other) {}

    /**
     * Barbearia com Ana e Bruno, serviços Corte e Barba e 8 agendamentos em DAY1/DAY2 (7 no período),
     * além de uma segunda barbearia com 1 agendamento no mesmo período.
     */
    private Scenario scenario() {
        Shop shop = openShop();
        UUID tenant = shop.tenant().tenantId();
        UUID barba = createService(shop.owner(), "Barba", List.of(shop.barberA()));
        UUID customer = createCustomer(shop.owner(), "Cliente Dashboard");
        UUID tricky = createCustomer(shop.owner(), "Outro");
        ownerJdbc().update("update customers set name = ? where id = ?", "=HYPERLINK(\"x\") Silva", tricky);
        UUID a = shop.barberA();
        UUID b = shop.barberB();
        UUID corte = shop.serviceId();

        insert(tenant, customer, a, corte, "Corte", 4500, DAY1.atTime(10, 0), "COMPLETED", "STAFF", null);
        insert(tenant, customer, a, barba, "Barba", 3000, DAY1.atTime(11, 0), "COMPLETED", "STAFF", null);
        insert(tenant, tricky, b, corte, "Corte", 4500, DAY1.atTime(12, 0), "NO_SHOW", "STAFF", null);
        insert(tenant, customer, b, corte, "Corte", 4500, DAY2.atTime(10, 0), "CANCELLED", "ONLINE", "CUSTOMER");
        insert(tenant, customer, a, corte, "Corte", 4500, DAY2.atTime(11, 0), "CANCELLED", "STAFF", "STAFF");
        insert(tenant, customer, b, corte, "Corte", 5000, DAY2.atTime(12, 0), "COMPLETED", "STAFF", null);
        insert(tenant, customer, a, corte, "Corte", 4500, DAY2.atTime(23, 30), "COMPLETED", "STAFF", null);
        // Fora do período.
        insert(tenant, customer, a, corte, "Corte", 4500, DAY1.minusDays(1).atTime(10, 0), "COMPLETED", "STAFF", null);

        Shop other = openShop();
        UUID otherCustomer = createCustomer(other.owner(), "Cliente de Outra");
        insert(other.tenant().tenantId(), otherCustomer, other.barberA(), other.serviceId(), "Corte", 99900,
                DAY1.atTime(10, 0), "COMPLETED", "STAFF", null);
        return new Scenario(shop, other.tenant());
    }

    private static void insert(UUID tenant, UUID customer, UUID barber, UUID service, String serviceName, int price,
                               LocalDateTime local, String status, String source, String cancelledBy) {
        Instant start = local.atZone(SAO_PAULO).toInstant();
        ownerJdbc().update("""
                insert into appointments (id, tenant_id, customer_id, barber_id, service_id, starts_at, ends_at,
                    service_name, price_cents, duration_minutes, status, source, cancelled_by, cancelled_at)
                values (?, ?, ?, ?, ?, ?, ?, ?, ?, 30, ?, ?, ?, ?)""",
                UUID.randomUUID(), tenant, customer, barber, service, Timestamp.from(start),
                Timestamp.from(start.plus(30, ChronoUnit.MINUTES)), serviceName, price, status, source,
                cancelledBy, cancelledBy == null ? null : Timestamp.from(start.minus(1, ChronoUnit.HOURS)));
    }

    private static String range(LocalDate from, LocalDate to) {
        return "/api/dashboard?from=" + from + "&to=" + to;
    }

    private static String csv(ApiClient client, String type, LocalDate from, LocalDate to) {
        ApiClient.BinaryResponse res = client.getBytes(
                "/api/dashboard/report?type=" + type + "&from=" + from + "&to=" + to);
        assertThat(res.status()).isEqualTo(200);
        return new String(res.body(), StandardCharsets.UTF_8);
    }

    private static List<String> permissions(ApiClient client) {
        JsonNode list = client.get("/api/me").json().path("permissions");
        return list.values().stream().map(JsonNode::asString).toList();
    }
}
