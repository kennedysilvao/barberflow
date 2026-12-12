package br.com.barberflow.auth;

import static org.assertj.core.api.Assertions.assertThat;

import br.com.barberflow.support.ApiClient;
import br.com.barberflow.support.IntegrationTest;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

class AuthFlowIntegrationTest extends IntegrationTest {

    @Nested
    class Registration {

        @Test
        void createsTenantOwnerAndAuthenticatedSession() {
            ApiClient client = newClient();
            String slug = unique("barbearia");
            ApiClient.Response res = client.post("/api/auth/register", registrationBody(slug, slug + "@teste.com"));

            assertThat(res.status()).isEqualTo(201);
            assertThat(res.json().path("tenant").path("slug").asString()).isEqualTo(slug);
            assertThat(res.json().path("tenant").path("role").asString()).isEqualTo("OWNER");
            assertThat(res.json().path("permissions").toString()).contains("TENANT_SETTINGS_MANAGE");

            ApiClient.Response me = client.get("/api/me");
            assertThat(me.status()).isEqualTo(200);
            assertThat(me.json().path("user").path("email").asString()).isEqualTo(slug + "@teste.com");

            Integer settings = ownerJdbc().queryForObject(
                    "select count(*) from tenant_settings ts join tenants t on t.id = ts.tenant_id where t.slug = ?",
                    Integer.class, slug);
            assertThat(settings).isEqualTo(1);
        }

        @Test
        void normalizesSlugAndEmail() {
            ApiClient client = newClient();
            String base = unique("Barbearia");
            Map<String, Object> body = registrationBody("  " + base.toUpperCase() + " Centro ", base.toUpperCase() + "@Teste.COM");
            ApiClient.Response res = client.post("/api/auth/register", body);
            assertThat(res.status()).isEqualTo(201);
            assertThat(res.json().path("tenant").path("slug").asString()).isEqualTo(base.toLowerCase() + "-centro");
            assertThat(res.json().path("user").path("email").asString()).isEqualTo(base.toLowerCase() + "@teste.com");
        }

        @Test
        void rejectsDuplicateSlugAndEmail() {
            RegisteredTenant existing = registerTenant();

            ApiClient.Response sameSlug = newClient().post("/api/auth/register",
                    registrationBody(existing.slug(), unique("x") + "@teste.com"));
            assertThat(sameSlug.status()).isEqualTo(409);
            assertThat(sameSlug.code()).isEqualTo("SLUG_TAKEN");

            ApiClient.Response sameEmail = newClient().post("/api/auth/register",
                    registrationBody(unique("outra"), existing.ownerEmail()));
            assertThat(sameEmail.status()).isEqualTo(409);
            assertThat(sameEmail.code()).isEqualTo("EMAIL_TAKEN");
        }

        @Test
        void rejectsInvalidInput() {
            Map<String, Object> weak = registrationBody(unique("b"), unique("e") + "@teste.com");
            weak.put("password", "curta");
            assertThat(newClient().post("/api/auth/register", weak).code()).isEqualTo("WEAK_PASSWORD");

            Map<String, Object> reserved = registrationBody("admin", unique("e") + "@teste.com");
            assertThat(newClient().post("/api/auth/register", reserved).code()).isEqualTo("INVALID_SLUG");

            Map<String, Object> noTerms = registrationBody(unique("b"), unique("e") + "@teste.com");
            noTerms.put("acceptTerms", false);
            ApiClient.Response res = newClient().post("/api/auth/register", noTerms);
            assertThat(res.status()).isEqualTo(400);
            assertThat(res.json().path("errors").has("acceptTerms")).isTrue();
        }
    }

    @Nested
    class LoginAndSession {

        @Test
        void loginSetsSecureSessionCookieAndLogoutEndsSession() {
            RegisteredTenant t = registerTenant();
            ApiClient client = newClient();
            ApiClient.Response res = client.post("/api/auth/login",
                    Map.of("email", t.ownerEmail(), "password", DEFAULT_PASSWORD));

            assertThat(res.status()).isEqualTo(200);
            assertThat(res.json().path("tenant").path("id").asString()).isEqualTo(t.tenantId().toString());
            List<String> setCookies = res.headers().allValues("Set-Cookie");
            String session = setCookies.stream().filter(c -> c.startsWith("BF_SESSION=")).findFirst().orElseThrow();
            assertThat(session).contains("HttpOnly").contains("SameSite=Lax");
            assertThat(client.get("/api/me").status()).isEqualTo(200);

            assertThat(client.post("/api/auth/logout", null).status()).isEqualTo(204);
            assertThat(client.get("/api/me").status()).isEqualTo(401);
        }

        @Test
        void sessionIdChangesOnLogin() {
            RegisteredTenant t = registerTenant();
            ApiClient client = login(t.ownerEmail(), DEFAULT_PASSWORD);
            String first = client.cookie("BF_SESSION");
            client.post("/api/auth/login", Map.of("email", t.ownerEmail(), "password", DEFAULT_PASSWORD));
            assertThat(client.cookie("BF_SESSION")).isNotEqualTo(first);
        }

        @Test
        void wrongPasswordAndUnknownEmailGetIdenticalResponse() {
            RegisteredTenant t = registerTenant();
            ApiClient.Response wrong = newClient().post("/api/auth/login",
                    Map.of("email", t.ownerEmail(), "password", "SenhaErrada1"));
            ApiClient.Response unknown = newClient().post("/api/auth/login",
                    Map.of("email", unique("ninguem") + "@teste.com", "password", "SenhaErrada1"));

            assertThat(wrong.status()).isEqualTo(401);
            assertThat(unknown.status()).isEqualTo(401);
            assertThat(wrong.json()).isEqualTo(unknown.json());
        }

        @Test
        void blocksAfterRepeatedFailuresEvenWithCorrectPassword() {
            RegisteredTenant t = registerTenant();
            for (int i = 0; i < 5; i++) {
                assertThat(newClient().post("/api/auth/login",
                        Map.of("email", t.ownerEmail(), "password", "Errada" + i + "x")).status()).isEqualTo(401);
            }
            ApiClient.Response blocked = newClient().post("/api/auth/login",
                    Map.of("email", t.ownerEmail(), "password", DEFAULT_PASSWORD));
            assertThat(blocked.status()).isEqualTo(429);
        }

        @Test
        void unknownEmailIsRateLimitedTheSameWay() {
            String email = unique("fantasma") + "@teste.com";
            for (int i = 0; i < 5; i++) {
                newClient().post("/api/auth/login", Map.of("email", email, "password", "Errada" + i + "x"));
            }
            assertThat(newClient().post("/api/auth/login", Map.of("email", email, "password", "x1")).status())
                    .isEqualTo(429);
        }

        @Test
        void protectedEndpointsRequireAuthentication() {
            ApiClient anonymous = newClient();
            assertThat(anonymous.get("/api/me").status()).isEqualTo(401);
            assertThat(anonymous.get("/api/tenant").status()).isEqualTo(401);
            assertThat(anonymous.get("/api/team").status()).isEqualTo(401);
        }

        @Test
        void stateChangingRequestsRequireCsrfToken() {
            RegisteredTenant t = registerTenant();
            ApiClient.Response res = t.owner().postWithoutCsrf("/api/auth/password/change",
                    Map.of("currentPassword", DEFAULT_PASSWORD, "newPassword", "NovaSenha123"));
            assertThat(res.status()).isEqualTo(403);
            assertThat(res.code()).isEqualTo("CSRF_INVALID");

            ApiClient.Response login = newClient().postWithoutCsrf("/api/auth/login",
                    Map.of("email", t.ownerEmail(), "password", DEFAULT_PASSWORD));
            assertThat(login.status()).isEqualTo(403);
        }
    }

    @Nested
    class Passwords {

        private static final Pattern TOKEN = Pattern.compile("token=([A-Za-z0-9_-]+)");

        @Test
        void resetFlowChangesPasswordAndEndsExistingSessions() {
            RegisteredTenant t = registerTenant();
            ApiClient otherDevice = login(t.ownerEmail(), DEFAULT_PASSWORD);

            assertThat(newClient().post("/api/auth/password/forgot", Map.of("email", t.ownerEmail())).status())
                    .isEqualTo(202);
            String body = mail.lastTo(t.ownerEmail()).orElseThrow().textBody();
            Matcher m = TOKEN.matcher(body);
            assertThat(m.find()).isTrue();
            String token = m.group(1);

            assertThat(newClient().post("/api/auth/password/reset",
                    Map.of("token", token, "newPassword", "NovaSenha456")).status()).isEqualTo(204);

            assertThat(otherDevice.get("/api/me").status()).isEqualTo(401);
            assertThat(newClient().post("/api/auth/login",
                    Map.of("email", t.ownerEmail(), "password", DEFAULT_PASSWORD)).status()).isEqualTo(401);
            login(t.ownerEmail(), "NovaSenha456");

            ApiClient.Response reuse = newClient().post("/api/auth/password/reset",
                    Map.of("token", token, "newPassword", "OutraSenha789"));
            assertThat(reuse.status()).isEqualTo(422);
            assertThat(reuse.code()).isEqualTo("INVALID_RESET_TOKEN");
        }

        @Test
        void forgotPasswordDoesNotRevealUnknownEmail() {
            String email = unique("ninguem") + "@teste.com";
            assertThat(newClient().post("/api/auth/password/forgot", Map.of("email", email)).status()).isEqualTo(202);
            assertThat(mail.countTo(email)).isZero();
        }

        @Test
        void storesOnlyTokenHash() {
            RegisteredTenant t = registerTenant();
            newClient().post("/api/auth/password/forgot", Map.of("email", t.ownerEmail()));
            Matcher m = TOKEN.matcher(mail.lastTo(t.ownerEmail()).orElseThrow().textBody());
            assertThat(m.find()).isTrue();
            String token = m.group(1);
            Integer plain = ownerJdbc().queryForObject(
                    "select count(*) from password_reset_tokens where token_hash = convert_to(?, 'UTF8')",
                    Integer.class, token);
            Integer hashed = ownerJdbc().queryForObject(
                    "select count(*) from password_reset_tokens where token_hash = sha256(convert_to(?, 'UTF8'))",
                    Integer.class, token);
            assertThat(plain).isZero();
            assertThat(hashed).isEqualTo(1);
        }

        @Test
        void changePasswordValidatesCurrentAndEndsOtherSessions() {
            RegisteredTenant t = registerTenant();
            ApiClient otherDevice = login(t.ownerEmail(), DEFAULT_PASSWORD);

            ApiClient.Response wrong = t.owner().post("/api/auth/password/change",
                    Map.of("currentPassword", "Incorreta123", "newPassword", "NovaSenha123"));
            assertThat(wrong.status()).isEqualTo(422);
            assertThat(wrong.code()).isEqualTo("INVALID_CURRENT_PASSWORD");

            assertThat(t.owner().post("/api/auth/password/change",
                    Map.of("currentPassword", DEFAULT_PASSWORD, "newPassword", "NovaSenha123")).status()).isEqualTo(204);

            assertThat(t.owner().get("/api/me").status()).as("sessão atual continua").isEqualTo(200);
            assertThat(otherDevice.get("/api/me").status()).as("outras sessões encerradas").isEqualTo(401);
            login(t.ownerEmail(), "NovaSenha123");
        }

        @Test
        void passwordsAreHashedWithArgon2() {
            RegisteredTenant t = registerTenant();
            String hash = ownerJdbc().queryForObject("select password_hash from users where id = ?",
                    String.class, t.ownerUserId());
            assertThat(hash).startsWith("{argon2}$argon2id$");
        }
    }
}
