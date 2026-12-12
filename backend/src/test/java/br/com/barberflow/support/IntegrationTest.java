package br.com.barberflow.support;

import java.util.HashMap;
import java.util.Map;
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

    protected ApiClient login(String email, String password) {
        ApiClient client = newClient();
        ApiClient.Response res = client.post("/api/auth/login", Map.of("email", email, "password", password));
        assertThat(res.status()).as("login: %s", res.json()).isEqualTo(200);
        return client;
    }
}
