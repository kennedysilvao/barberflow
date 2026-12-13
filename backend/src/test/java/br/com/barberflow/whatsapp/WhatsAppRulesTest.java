package br.com.barberflow.whatsapp;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class WhatsAppRulesTest {

    @Test
    void webhookSignatureIsHmacSha256OfTheRawBody() {
        byte[] body = "{\"object\":\"whatsapp_business_account\"}".getBytes(StandardCharsets.UTF_8);
        String header = WebhookSignature.sign(body, "segredo");
        assertThat(header).startsWith("sha256=").hasSize(7 + 64);
        assertThat(WebhookSignature.isValid(body, header, "segredo")).isTrue();
        assertThat(WebhookSignature.isValid(body, header.toUpperCase().replace("SHA256=", "sha256="), "segredo")).isTrue();
        assertThat(WebhookSignature.isValid(body, header, "outro")).isFalse();
        assertThat(WebhookSignature.isValid("{}".getBytes(StandardCharsets.UTF_8), header, "segredo")).isFalse();
        assertThat(WebhookSignature.isValid(body, null, "segredo")).isFalse();
        assertThat(WebhookSignature.isValid(body, "sha256=zz", "segredo")).isFalse();
        assertThat(WebhookSignature.isValid(body, header, "")).isFalse();
    }

    @Test
    void metaErrorsAreClassified() {
        assertThat(MetaApiException.classify(401, 190)).isEqualTo(MetaApiException.Kind.AUTH);
        assertThat(MetaApiException.classify(403, 200)).isEqualTo(MetaApiException.Kind.AUTH);
        assertThat(MetaApiException.classify(400, 130429)).isEqualTo(MetaApiException.Kind.RATE_LIMIT);
        assertThat(MetaApiException.classify(400, 131056)).isEqualTo(MetaApiException.Kind.RATE_LIMIT);
        assertThat(MetaApiException.classify(429, null)).isEqualTo(MetaApiException.Kind.RATE_LIMIT);
        assertThat(MetaApiException.classify(500, 131000)).isEqualTo(MetaApiException.Kind.TEMPORARY);
        assertThat(MetaApiException.classify(503, null)).isEqualTo(MetaApiException.Kind.TEMPORARY);
        assertThat(MetaApiException.classify(0, null)).isEqualTo(MetaApiException.Kind.TEMPORARY);
        assertThat(MetaApiException.classify(400, 132001)).isEqualTo(MetaApiException.Kind.PERMANENT);
        assertThat(MetaApiException.classify(400, 100)).isEqualTo(MetaApiException.Kind.PERMANENT);
    }

    @Test
    void deliveryStatusOnlyMovesForward() {
        assertThat(MessageStatus.ACCEPTED.canAdvanceTo(MessageStatus.SENT)).isTrue();
        assertThat(MessageStatus.SENT.canAdvanceTo(MessageStatus.READ)).isTrue();
        assertThat(MessageStatus.READ.canAdvanceTo(MessageStatus.DELIVERED)).isFalse();
        assertThat(MessageStatus.DELIVERED.canAdvanceTo(MessageStatus.DELIVERED)).isFalse();
        assertThat(MessageStatus.DELIVERED.canAdvanceTo(MessageStatus.FAILED)).isTrue();
        assertThat(MessageStatus.READ.canAdvanceTo(MessageStatus.FAILED)).isFalse();
        assertThat(MessageStatus.FAILED.canAdvanceTo(MessageStatus.DELIVERED)).isFalse();
        assertThat(MessageStatus.fromWebhook("delivered")).isEqualTo(MessageStatus.DELIVERED);
        assertThat(MessageStatus.fromWebhook("deleted")).isNull();
    }

    @Test
    void freeTextOnlyInsideThe24HourWindow() {
        Instant inbound = Instant.parse("2026-12-01T10:00:00Z");
        assertThat(ConversationWindow.allows(false, inbound, inbound.plus(Duration.ofHours(23)))).isTrue();
        assertThat(ConversationWindow.allows(false, inbound, inbound.plus(Duration.ofHours(24)))).isFalse();
        assertThat(ConversationWindow.allows(false, null, inbound)).isFalse();
        assertThat(ConversationWindow.allows(true, null, inbound)).isTrue();
    }
}
