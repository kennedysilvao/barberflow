package br.com.barberflow.barber;

import static org.assertj.core.api.Assertions.assertThat;

import br.com.barberflow.support.ApiClient;
import br.com.barberflow.support.IntegrationTest;
import br.com.barberflow.support.Settings;
import br.com.barberflow.support.TestImages;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

class BarberIntegrationTest extends IntegrationTest {

    @Test
    void ownerCreatesListsUpdatesAndDeactivatesBarber() {
        RegisteredTenant t = registerTenant();
        ApiClient.Response created = t.owner().post("/api/barbers", Map.of(
                "name", "  João Silva ", "phone", "(11) 98888-7777", "email", "Joao@Teste.com", "bio", "Degradê"));
        assertThat(created.status()).isEqualTo(201);
        assertThat(created.json().path("name").asString()).isEqualTo("João Silva");
        assertThat(created.json().path("phone").asString()).isEqualTo("5511988887777");
        assertThat(created.json().path("email").asString()).isEqualTo("joao@teste.com");
        assertThat(created.json().path("status").asString()).isEqualTo("ACTIVE");
        String id = created.json().path("id").asString();

        assertThat(t.owner().get("/api/barbers").json().size()).isEqualTo(1);

        ApiClient.Response updated = t.owner().put("/api/barbers/" + id,
                Map.of("name", "João S.", "phone", "11 3333-4444"));
        assertThat(updated.status()).isEqualTo(200);
        assertThat(updated.json().path("phone").asString()).isEqualTo("551133334444");
        assertThat(updated.json().path("email").isNull()).isTrue();

        ApiClient.Response inactive = t.owner().put("/api/barbers/" + id + "/status", Map.of("status", "INACTIVE"));
        assertThat(inactive.json().path("status").asString()).isEqualTo("INACTIVE");
    }

    @Test
    void validatesInput() {
        RegisteredTenant t = registerTenant();
        ApiClient.Response badPhone = t.owner().post("/api/barbers", Map.of("name", "Ana", "phone", "12345"));
        assertThat(badPhone.status()).isEqualTo(422);
        assertThat(badPhone.code()).isEqualTo("INVALID_PHONE");

        ApiClient.Response noName = t.owner().post("/api/barbers", Map.of("name", " ", "phone", "11988887777"));
        assertThat(noName.status()).isEqualTo(400);
        assertThat(noName.json().path("errors").path("name").isMissingNode()).isFalse();
    }

    @Test
    void linksBarberToTeamMemberOnlyOnce() {
        RegisteredTenant t = registerTenant();
        UUID member = addMember(t.tenantId(), unique("barbeiro") + "@teste.com", "BARBER");

        Map<String, Object> body = new HashMap<>(Map.of("name", "Carlos", "phone", "11988887777"));
        body.put("memberId", member.toString());
        ApiClient.Response linked = t.owner().post("/api/barbers", body);
        assertThat(linked.status()).isEqualTo(201);
        assertThat(linked.json().path("member").path("id").asString()).isEqualTo(member.toString());

        ApiClient.Response again = t.owner().post("/api/barbers", body);
        assertThat(again.status()).isEqualTo(409);
        assertThat(again.code()).isEqualTo("MEMBER_ALREADY_LINKED");
    }

    @Test
    void cannotLinkMemberOfAnotherTenant() {
        RegisteredTenant a = registerTenant();
        RegisteredTenant b = registerTenant();
        Map<String, Object> body = new HashMap<>(Map.of("name", "Intruso", "phone", "11988887777"));
        body.put("memberId", b.ownerMembershipId().toString());

        ApiClient.Response res = a.owner().post("/api/barbers", body);
        assertThat(res.status()).isEqualTo(422);
        assertThat(res.code()).isEqualTo("INVALID_MEMBER");
    }

    @Test
    void photoIsReencodedWithoutMetadataAndScopedToTenant() throws IOException {
        RegisteredTenant a = registerTenant();
        RegisteredTenant b = registerTenant();
        UUID barber = createBarber(a.owner(), "Foto");

        ApiClient.Response uploaded = a.owner().putFile("/api/barbers/" + barber + "/photo", "foto.jpg",
                "image/jpeg", TestImages.jpegWithExif(1600, 1200, "GPS-SEGREDO"));
        assertThat(uploaded.status()).as("%s", uploaded.json()).isEqualTo(200);
        String url = uploaded.json().path("photoUrl").asString();
        assertThat(url).startsWith("/api/media/");

        ApiClient.BinaryResponse image = a.owner().getBytes(url);
        assertThat(image.status()).isEqualTo(200);
        assertThat(image.headers().firstValue("content-type")).hasValue("image/jpeg");
        assertThat(image.headers().firstValue("x-content-type-options")).hasValue("nosniff");
        assertThat(TestImages.contains(image.body(), "GPS-SEGREDO")).as("metadados removidos").isFalse();
        BufferedImage decoded = ImageIO.read(new ByteArrayInputStream(image.body()));
        assertThat(Math.max(decoded.getWidth(), decoded.getHeight())).isEqualTo(512);

        assertThat(b.owner().getBytes(url).status()).as("outra barbearia").isEqualTo(404);

        ApiClient.Response removed = a.owner().delete("/api/barbers/" + barber + "/photo");
        assertThat(removed.json().path("photoUrl").isNull()).isTrue();
        assertThat(a.owner().getBytes(url).status()).isEqualTo(404);
    }

    @Test
    void rejectsFilesThatAreNotPngOrJpeg() {
        RegisteredTenant t = registerTenant();
        UUID barber = createBarber(t.owner(), "SVG");
        byte[] svg = "<svg xmlns=\"http://www.w3.org/2000/svg\"><script>alert(1)</script></svg>".getBytes();

        ApiClient.Response res = t.owner().putFile("/api/barbers/" + barber + "/photo", "x.png", "image/png", svg);
        assertThat(res.status()).isEqualTo(422);
        assertThat(res.code()).isEqualTo("INVALID_IMAGE");
    }

    @Test
    void managerManagesBarbersOnlyWhileTheOwnerAllows() {
        RegisteredTenant t = registerTenant();
        String email = unique("gerente") + "@teste.com";
        addMember(t.tenantId(), email, "MANAGER");
        ApiClient manager = login(email, DEFAULT_PASSWORD);

        assertThat(manager.post("/api/barbers", Map.of("name", "Pelo gerente", "phone", "11988887777")).status())
                .isEqualTo(201);

        assertThat(t.owner().put("/api/tenant/settings", Settings.body(false)).status()).isEqualTo(200);

        assertThat(manager.post("/api/barbers", Map.of("name", "Bloqueado", "phone", "11988887777")).status())
                .isEqualTo(403);
        assertThat(manager.get("/api/me").json().path("permissions").toString()).doesNotContain("BARBERS_MANAGE");
        assertThat(manager.get("/api/barbers").status()).isEqualTo(200);
    }

    @Test
    void barberRoleCanViewButNotManage() {
        RegisteredTenant t = registerTenant();
        String email = unique("barbeiro") + "@teste.com";
        addMember(t.tenantId(), email, "BARBER");
        ApiClient barber = login(email, DEFAULT_PASSWORD);

        assertThat(barber.get("/api/barbers").status()).isEqualTo(200);
        assertThat(barber.post("/api/barbers", Map.of("name", "X", "phone", "11988887777")).status()).isEqualTo(403);
    }
}
