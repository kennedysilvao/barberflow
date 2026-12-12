package br.com.barberflow.team;

import static org.assertj.core.api.Assertions.assertThat;

import br.com.barberflow.support.ApiClient;
import br.com.barberflow.support.IntegrationTest;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

class TeamIntegrationTest extends IntegrationTest {

    private static final Pattern TOKEN = Pattern.compile("token=([A-Za-z0-9_-]+)");
    private static final String NEW_PASSWORD = "Tesoura2027";

    private record Invite(String id, String email) {}

    private Invite invite(RegisteredTenant t, String role, UUID barberId) {
        String email = unique("convidado") + "@teste.com";
        Map<String, Object> body = new HashMap<>(Map.of("fullName", "Pessoa Convidada", "email", email, "role", role));
        if (barberId != null) {
            body.put("barberId", barberId.toString());
        }
        ApiClient.Response res = t.owner().post("/api/team/invitations", body);
        assertThat(res.status()).as("%s", res.json()).isEqualTo(201);
        return new Invite(res.json().path("id").asString(), email);
    }

    private String tokenSentTo(String email) {
        Matcher m = TOKEN.matcher(mail.lastTo(email).orElseThrow().textBody());
        assertThat(m.find()).isTrue();
        return m.group(1);
    }

    private ApiClient.Response accept(ApiClient client, String token, String password) {
        return client.post("/api/auth/invitations/accept",
                Map.of("token", token, "password", password, "acceptTerms", true));
    }

    @Test
    void invitedPersonCreatesOwnPasswordAndIsLinkedToBarber() {
        RegisteredTenant t = registerTenant();
        UUID barber = createBarber(t.owner(), "Barbeiro convidado");
        Invite inv = invite(t, "BARBER", barber);

        String body = mail.lastTo(inv.email()).orElseThrow().textBody();
        assertThat(body).contains("/convite?token=");
        String token = tokenSentTo(inv.email());

        ApiClient guest = newClient();
        ApiClient.Response preview = guest.post("/api/auth/invitations/preview", Map.of("token", token));
        assertThat(preview.status()).isEqualTo(200);
        assertThat(preview.json().path("email").asString()).isEqualTo(inv.email());
        assertThat(preview.json().path("role").asString()).isEqualTo("BARBER");

        ApiClient.Response accepted = accept(guest, token, NEW_PASSWORD);
        assertThat(accepted.status()).as("%s", accepted.json()).isEqualTo(200);
        assertThat(accepted.json().path("tenant").path("id").asString()).isEqualTo(t.tenantId().toString());
        assertThat(accepted.json().path("tenant").path("role").asString()).isEqualTo("BARBER");
        assertThat(guest.get("/api/me").status()).as("sessão iniciada").isEqualTo(200);

        ApiClient.Response barberView = t.owner().get("/api/barbers/" + barber);
        assertThat(barberView.json().path("member").path("email").asString()).isEqualTo(inv.email());
        assertThat(t.owner().get("/api/team").json().size()).isEqualTo(2);
        assertThat(t.owner().get("/api/team/invitations").json().size()).isZero();

        login(inv.email(), NEW_PASSWORD);
        assertThat(accept(newClient(), token, NEW_PASSWORD).code()).as("uso único").isEqualTo("INVALID_INVITATION");
    }

    @Test
    void expiredOrCancelledInvitationsCannotBeUsed() {
        RegisteredTenant t = registerTenant();
        Invite expired = invite(t, "MANAGER", null);
        ownerJdbc().update("update team_invitations set expires_at = now() - interval '1 minute' where id = ?::uuid",
                expired.id());
        assertThat(newClient().post("/api/auth/invitations/preview", Map.of("token", tokenSentTo(expired.email())))
                .code()).isEqualTo("INVALID_INVITATION");

        Invite cancelled = invite(t, "MANAGER", null);
        assertThat(t.owner().delete("/api/team/invitations/" + cancelled.id()).status()).isEqualTo(204);
        assertThat(accept(newClient(), tokenSentTo(cancelled.email()), NEW_PASSWORD).code())
                .isEqualTo("INVALID_INVITATION");
    }

    @Test
    void resendIssuesNewLinkAndInvalidatesThePreviousOne() {
        RegisteredTenant t = registerTenant();
        Invite inv = invite(t, "BARBER", null);
        String first = tokenSentTo(inv.email());

        Map<String, Object> again = Map.of("fullName", "Outra", "email", inv.email(), "role", "BARBER");
        ApiClient.Response duplicate = t.owner().post("/api/team/invitations", again);
        assertThat(duplicate.status()).isEqualTo(409);
        assertThat(duplicate.code()).isEqualTo("INVITATION_PENDING");

        assertThat(t.owner().post("/api/team/invitations/" + inv.id() + "/resend", null).status()).isEqualTo(200);
        String second = tokenSentTo(inv.email());
        assertThat(second).isNotEqualTo(first);
        assertThat(mail.countTo(inv.email())).isEqualTo(2);

        assertThat(accept(newClient(), first, NEW_PASSWORD).code()).isEqualTo("INVALID_INVITATION");
        assertThat(accept(newClient(), second, NEW_PASSWORD).status()).isEqualTo(200);
    }

    @Test
    void rejectsEmailThatAlreadyHasAnAccount() {
        RegisteredTenant a = registerTenant();
        RegisteredTenant b = registerTenant();
        ApiClient.Response res = a.owner().post("/api/team/invitations",
                Map.of("fullName", "Dono de B", "email", b.ownerEmail(), "role", "MANAGER"));
        assertThat(res.status()).isEqualTo(409);
        assertThat(res.code()).isEqualTo("EMAIL_TAKEN");
    }

    @Test
    void weakPasswordKeepsInvitationUsable() {
        RegisteredTenant t = registerTenant();
        Invite inv = invite(t, "BARBER", null);
        String token = tokenSentTo(inv.email());

        ApiClient.Response weak = accept(newClient(), token, "fraca");
        assertThat(weak.status()).isEqualTo(422);
        assertThat(weak.code()).isEqualTo("WEAK_PASSWORD");
        assertThat(accept(newClient(), token, NEW_PASSWORD).status()).isEqualTo(200);
    }

    @Test
    void ownerCannotBeChangedNorInvited() {
        RegisteredTenant t = registerTenant();
        ApiClient.Response change = t.owner().put("/api/team/" + t.ownerMembershipId(),
                Map.of("role", "BARBER", "status", "DISABLED"));
        assertThat(change.status()).isEqualTo(422);
        assertThat(change.code()).isEqualTo("OWNER_IMMUTABLE");

        ApiClient.Response ownerInvite = t.owner().post("/api/team/invitations",
                Map.of("fullName", "Sócio", "email", unique("socio") + "@teste.com", "role", "OWNER"));
        assertThat(ownerInvite.code()).isEqualTo("INVALID_ROLE");
    }

    @Test
    void roleChangesAndDisablingApplyOnNextRequest() {
        RegisteredTenant t = registerTenant();
        Invite inv = invite(t, "BARBER", null);
        ApiClient member = newClient();
        assertThat(accept(member, tokenSentTo(inv.email()), NEW_PASSWORD).status()).isEqualTo(200);
        String membershipId = t.owner().get("/api/team").json().get(1).path("id").asString();
        assertThat(member.get("/api/team").status()).isEqualTo(403);

        t.owner().put("/api/team/" + membershipId, Map.of("role", "MANAGER", "status", "ACTIVE"));
        assertThat(member.get("/api/team").status()).isEqualTo(200);

        t.owner().put("/api/team/" + membershipId, Map.of("role", "MANAGER", "status", "DISABLED"));
        assertThat(member.get("/api/me").status()).isEqualTo(401);
    }

    @Test
    void managerSeesTeamButCannotInvite() {
        RegisteredTenant t = registerTenant();
        String email = unique("gerente") + "@teste.com";
        addMember(t.tenantId(), email, "MANAGER");
        ApiClient manager = login(email, DEFAULT_PASSWORD);

        assertThat(manager.get("/api/team/invitations").status()).isEqualTo(200);
        assertThat(manager.post("/api/team/invitations",
                Map.of("fullName", "X", "email", unique("x") + "@teste.com", "role", "BARBER")).status()).isEqualTo(403);
    }

    @Test
    void invitationOfBlockedBarbershopIsInvalid() {
        RegisteredTenant t = registerTenant();
        Invite inv = invite(t, "BARBER", null);
        ownerJdbc().update("update tenants set status = 'BLOCKED' where id = ?", t.tenantId());

        assertThat(newClient().post("/api/auth/invitations/preview", Map.of("token", tokenSentTo(inv.email())))
                .code()).isEqualTo("INVALID_INVITATION");
    }
}
