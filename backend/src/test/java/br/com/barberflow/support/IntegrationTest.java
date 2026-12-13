package br.com.barberflow.support;

import java.util.HashMap;
import java.util.Map;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Tag;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.postgresql.PostgreSQLContainer;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Base dos testes de integração: PostgreSQL real (Testcontainers), servidor HTTP
 * real em porta aleatória e o mesmo arranjo de usuários de produção (owner para o
 * Flyway, usuário de runtime sujeito a RLS para a aplicação).
 */
@Tag("integration")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(IntegrationTest.TestBeans.class)
public abstract class IntegrationTest {

    protected static final String APP_USER = "barberflow_app";
    protected static final String APP_PASSWORD = "app-test";
    protected static final String DEFAULT_PASSWORD = "Senha123forte";

    protected static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:18-alpine")
            .withDatabaseName("barberflow")
            .withUsername("barberflow_owner")
            .withPassword("owner-test")
            .withInitScript("db/test-init.sql");

    private static final AtomicInteger SEQ = new AtomicInteger();

    /** Graph API simulada (nenhum teste fala com a Meta de verdade). */
    protected static final MetaStub META = new MetaStub();
    protected static final String META_APP_SECRET = "segredo-de-teste-do-app";
    protected static final String META_VERIFY_TOKEN = "verificacao-de-teste";

    static {
        POSTGRES.start();
    }

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", () -> APP_USER);
        registry.add("spring.datasource.password", () -> APP_PASSWORD);
        registry.add("spring.flyway.user", POSTGRES::getUsername);
        registry.add("spring.flyway.password", POSTGRES::getPassword);
        registry.add("server.servlet.session.cookie.secure", () -> "false");
        // Todos os testes vêm de 127.0.0.1: o limite por IP fica alto; o por e-mail é testado.
        registry.add("app.security.login.max-failures-per-ip", () -> "100000");
        registry.add("app.public-booking.browse-per-ip", () -> "100000");
        registry.add("app.public-booking.bookings-per-ip", () -> "100000");
        registry.add("app.public-booking.lookups-per-ip", () -> "100000");
        // Chave aleatória por execução; os processos agendados são chamados direto pelos testes.
        byte[] key = new byte[32];
        new java.security.SecureRandom().nextBytes(key);
        String encodedKey = java.util.Base64.getEncoder().encodeToString(key);
        registry.add("app.security.credentials-key", () -> encodedKey);
        registry.add("app.whatsapp.graph-base-url", META::baseUrl);
        registry.add("app.whatsapp.app-secret", () -> META_APP_SECRET);
        registry.add("app.whatsapp.webhook-verify-token", () -> META_VERIFY_TOKEN);
        registry.add("app.notifications.jobs-enabled", () -> "false");
        registry.add("app.notifications.batch-size", () -> "500");
    }

    @TestConfiguration
    static class TestBeans {
        @Bean
        @Primary
        RecordingEmailSender recordingEmailSender() {
            return new RecordingEmailSender();
        }
    }

    @LocalServerPort
    protected int port;

    @Autowired
    protected RecordingEmailSender mail;

    @Autowired
    protected PasswordEncoder passwordEncoder;

    /** Acesso como dono do schema (ignora RLS): somente para preparar/inspecionar cenários. */
    protected static JdbcTemplate ownerJdbc() {
        return new JdbcTemplate(new DriverManagerDataSource(
                POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword()));
    }

    /** Conexão do usuário de runtime (sujeito a RLS), fora do Spring. */
    protected static DriverManagerDataSource appDataSource() {
        return new DriverManagerDataSource(POSTGRES.getJdbcUrl(), APP_USER, APP_PASSWORD);
    }

    protected ApiClient newClient() {
        return new ApiClient(port);
    }

    protected static String unique(String prefix) {
        return prefix + "-" + SEQ.incrementAndGet() + "-" + UUID.randomUUID().toString().substring(0, 6);
    }

    /** Barbearia cadastrada pela API, com o cliente do proprietário já autenticado. */
    public record RegisteredTenant(UUID tenantId, UUID ownerUserId, UUID ownerMembershipId,
                                   String slug, String ownerEmail, ApiClient owner) {}

    protected RegisteredTenant registerTenant() {
        String slug = unique("barbearia");
        String email = unique("dono") + "@teste.com";
        ApiClient client = newClient();
        ApiClient.Response res = client.post("/api/auth/register", registrationBody(slug, email));
        assertThat(res.status()).as("cadastro: %s", res.json()).isEqualTo(201);
        UUID tenantId = UUID.fromString(res.json().path("tenant").path("id").asString());
        UUID userId = UUID.fromString(res.json().path("user").path("id").asString());
        UUID membershipId = ownerJdbc().queryForObject(
                "select id from tenant_users where tenant_id = ? and user_id = ?", UUID.class, tenantId, userId);
        return new RegisteredTenant(tenantId, userId, membershipId, slug, email, client);
    }

    protected static Map<String, Object> registrationBody(String slug, String email) {
        Map<String, Object> body = new HashMap<>();
        body.put("barbershopName", "Barbearia " + slug);
        body.put("slug", slug);
        body.put("phone", "(11) 99999-0000");
        body.put("ownerName", "Dono " + slug);
        body.put("email", email);
        body.put("password", DEFAULT_PASSWORD);
        body.put("acceptTerms", true);
        return body;
    }

    /**
     * Cria um membro diretamente no banco (atalho para testes de autorização; o
     * fluxo real de convite é coberto em TeamIntegrationTest).
     */
    protected UUID addMember(UUID tenantId, String email, String role) {
        JdbcTemplate jdbc = ownerJdbc();
        UUID userId = UUID.randomUUID();
        UUID membershipId = UUID.randomUUID();
        jdbc.update("insert into users (id, email, password_hash, full_name) values (?, ?, ?, ?)",
                userId, email, passwordEncoder.encode(DEFAULT_PASSWORD), "Membro " + role);
        jdbc.update("insert into tenant_users (id, tenant_id, user_id, role) values (?, ?, ?, ?)",
                membershipId, tenantId, userId, role);
        return membershipId;
    }

    /** Cadastra um barbeiro pela API e devolve o ID. */
    protected UUID createBarber(ApiClient client, String name) {
        ApiClient.Response res = client.post("/api/barbers", Map.of("name", name, "phone", "(11) 98888-7777"));
        assertThat(res.status()).as("barbeiro: %s", res.json()).isEqualTo(201);
        return UUID.fromString(res.json().path("id").asString());
    }

    /** Cadastra um serviço pela API e devolve o ID. */
    protected UUID createService(ApiClient client, String name, java.util.Collection<UUID> barberIds) {
        ApiClient.Response res = client.post("/api/services", Map.of("name", name, "priceCents", 4500,
                "durationMinutes", 30, "barberIds", barberIds));
        assertThat(res.status()).as("serviço: %s", res.json()).isEqualTo(201);
        return UUID.fromString(res.json().path("id").asString());
    }

    protected static final ZoneId SAO_PAULO = ZoneId.of("America/Sao_Paulo");

    /** Barbearia aberta todos os dias, 09:00–18:00, com dois barbeiros e um serviço de 30 min feito pelos dois. */
    public record Shop(RegisteredTenant tenant, UUID barberA, UUID barberB, UUID serviceId) {
        public ApiClient owner() {
            return tenant.owner();
        }

        public String slug() {
            return tenant.slug();
        }
    }

    protected Shop openShop() {
        RegisteredTenant t = registerTenant();
        java.util.List<Map<String, Object>> days = java.util.Arrays.stream(java.time.DayOfWeek.values())
                .map(d -> Map.<String, Object>of("weekday", d.name(), "start", "09:00", "end", "18:00",
                        "breaks", java.util.List.of()))
                .toList();
        assertThat(t.owner().put("/api/business-hours", Map.of("days", days)).status()).isEqualTo(200);
        UUID a = createBarber(t.owner(), "Ana");
        UUID b = createBarber(t.owner(), "Bruno");
        UUID service = createService(t.owner(), "Corte", java.util.List.of(a, b));
        return new Shop(t, a, b, service);
    }

    /** Data futura dentro do limite padrão de dias (30) e fora da antecedência mínima. */
    protected static LocalDate futureDate() {
        return LocalDate.now(SAO_PAULO).plusDays(3);
    }

    /** Celular válido e único: (11) 9XXXX-XXXX. */
    protected static String uniquePhone() {
        return String.format("(11) 9%04d-%04d", SEQ.incrementAndGet() % 10000,
                java.util.concurrent.ThreadLocalRandom.current().nextInt(10000));
    }

    protected UUID createCustomer(ApiClient client, String name) {
        ApiClient.Response res = client.post("/api/customers", Map.of("name", name, "phone", uniquePhone()));
        assertThat(res.status()).as("cliente: %s", res.json()).isEqualTo(201);
        return UUID.fromString(res.json().path("id").asString());
    }

    /** Agendamento pelo painel; devolve a resposta para o teste conferir. */
    protected ApiClient.Response staffBooking(ApiClient client, UUID customerId, UUID serviceId, UUID barberId,
                                              LocalDate date, String time) {
        Map<String, Object> body = new HashMap<>();
        body.put("customerId", customerId);
        body.put("serviceId", serviceId);
        body.put("barberId", barberId);
        body.put("date", date.toString());
        body.put("time", time);
        return client.post("/api/appointments", body);
    }

    /** Usuário da plataforma (SUPER_ADMIN) autenticado. */
    protected ApiClient superAdmin() {
        String email = unique("admin") + "@plataforma.com";
        ownerJdbc().update("insert into users (id, email, password_hash, full_name, platform_role) "
                + "values (?, ?, ?, ?, 'SUPER_ADMIN')", UUID.randomUUID(), email,
                passwordEncoder.encode(DEFAULT_PASSWORD), "Admin da Plataforma");
        return login(email, DEFAULT_PASSWORD);
    }

    /** IDs numéricos únicos no formato da Meta. */
    protected static String metaId() {
        return String.valueOf(100_000_000_000L + SEQ.incrementAndGet() * 1000L
                + java.util.concurrent.ThreadLocalRandom.current().nextInt(1000));
    }

    /** Conecta o WhatsApp da barbearia (conta simulada) e devolve a conta. */
    protected MetaStub.Account connectWhatsApp(ApiClient admin, UUID tenantId) {
        MetaStub.Account account = META.register(metaId(), metaId(), "EAAtoken" + UUID.randomUUID().toString().replace("-", ""));
        ApiClient.Response res = admin.put("/api/admin/whatsapp/" + tenantId, Map.of(
                "phoneNumberId", account.phoneNumberId(), "businessAccountId", account.businessAccountId(),
                "accessToken", account.token()));
        assertThat(res.status()).as("whatsapp: %s", res.json()).isEqualTo(200);
        assertThat(res.json().path("integration").path("status").asString()).isEqualTo("CONNECTED");
        return account;
    }

    /** Cliente que autorizou mensagens pelo WhatsApp. */
    protected UUID createOptedInCustomer(ApiClient client, String name) {
        ApiClient.Response res = client.post("/api/customers", Map.of("name", name, "phone", uniquePhone(),
                "whatsappOptIn", true));
        assertThat(res.status()).as("cliente: %s", res.json()).isEqualTo(201);
        return UUID.fromString(res.json().path("id").asString());
    }

    protected ApiClient login(String email, String password) {
        ApiClient client = newClient();
        ApiClient.Response res = client.post("/api/auth/login", Map.of("email", email, "password", password));
        assertThat(res.status()).as("login: %s", res.json()).isEqualTo(200);
        return client;
    }
}
