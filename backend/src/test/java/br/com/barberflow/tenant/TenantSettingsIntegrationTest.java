package br.com.barberflow.tenant;

import static org.assertj.core.api.Assertions.assertThat;

import br.com.barberflow.support.ApiClient;
import br.com.barberflow.support.IntegrationTest;
import br.com.barberflow.support.Settings;
import br.com.barberflow.support.TestImages;
import java.util.Map;
import org.junit.jupiter.api.Test;

class TenantSettingsIntegrationTest extends IntegrationTest {

    @Test
    void ownerUpdatesBookingRulesAndTimezone() {
        RegisteredTenant t = registerTenant();
        ApiClient.Response defaults = t.owner().get("/api/tenant/settings");
        assertThat(defaults.json().path("timezone").asString()).isEqualTo("America/Sao_Paulo");
        assertThat(defaults.json().path("availableTimezones").toString()).contains("America/Manaus");

        Map<String, Object> body = Settings.body(true);
        body.put("minAdvanceMinutes", 120);
        body.put("slotIntervalMinutes", 30);
        body.put("autoConfirmAppointments", false);
        body.put("timezone", "America/Manaus");
        ApiClient.Response saved = t.owner().put("/api/tenant/settings", body);
        assertThat(saved.status()).isEqualTo(200);
        assertThat(saved.json().path("minAdvanceMinutes").asInt()).isEqualTo(120);
        assertThat(t.owner().get("/api/tenant").json().path("timezone").asString()).isEqualTo("America/Manaus");
    }

    @Test
    void rejectsInvalidSettings() {
        RegisteredTenant t = registerTenant();
        Map<String, Object> zone = Settings.body(true);
        zone.put("timezone", "Europe/Lisbon");
        assertThat(t.owner().put("/api/tenant/settings", zone).code()).isEqualTo("INVALID_TIMEZONE");

        Map<String, Object> slot = Settings.body(true);
        slot.put("slotIntervalMinutes", 7);
        assertThat(t.owner().put("/api/tenant/settings", slot).code()).isEqualTo("INVALID_SLOT_INTERVAL");

        Map<String, Object> days = Settings.body(true);
        days.put("maxDaysAhead", 0);
        assertThat(t.owner().put("/api/tenant/settings", days).status()).isEqualTo(400);
    }

    @Test
    void managerReadsButCannotChangeSettings() {
        RegisteredTenant t = registerTenant();
        String email = unique("gerente") + "@teste.com";
        addMember(t.tenantId(), email, "MANAGER");
        ApiClient manager = login(email, DEFAULT_PASSWORD);
        assertThat(manager.get("/api/tenant/settings").status()).isEqualTo(200);
        assertThat(manager.put("/api/tenant/settings", Settings.body(true)).status()).isEqualTo(403);
        assertThat(manager.putFile("/api/tenant/logo", "logo.png", "image/png", TestImages.png(64, 64, true)).status())
                .isEqualTo(403);
    }

    @Test
    void logoKeepsTransparencyAndCanBeReplacedAndRemoved() {
        RegisteredTenant t = registerTenant();
        ApiClient.Response first = t.owner().putFile("/api/tenant/logo", "logo.png", "image/png",
                TestImages.png(300, 200, true));
        assertThat(first.status()).as("%s", first.json()).isEqualTo(200);
        String firstUrl = first.json().path("logoUrl").asString();
        ApiClient.BinaryResponse image = t.owner().getBytes(firstUrl);
        assertThat(image.headers().firstValue("content-type")).hasValue("image/png");

        ApiClient.Response second = t.owner().putFile("/api/tenant/logo", "logo.jpg", "image/jpeg",
                TestImages.jpeg(100, 100));
        String secondUrl = second.json().path("logoUrl").asString();
        assertThat(secondUrl).isNotEqualTo(firstUrl);
        assertThat(t.owner().getBytes(firstUrl).status()).as("imagem anterior removida").isEqualTo(404);

        assertThat(t.owner().delete("/api/tenant/logo").json().path("logoUrl").isNull()).isTrue();
        Integer files = ownerJdbc().queryForObject("select count(*) from media_files where tenant_id = ?",
                Integer.class, t.tenantId());
        assertThat(files).isZero();
    }

    @Test
    void rejectsOversizedUpload() {
        RegisteredTenant t = registerTenant();
        byte[] big = new byte[5 * 1024 * 1024 + 512 * 1024];
        big[0] = (byte) 0x89;
        ApiClient.Response res = t.owner().putFile("/api/tenant/logo", "big.png", "image/png", big);
        assertThat(res.status()).isEqualTo(413);
        assertThat(res.code()).isEqualTo("FILE_TOO_LARGE");
    }
}
