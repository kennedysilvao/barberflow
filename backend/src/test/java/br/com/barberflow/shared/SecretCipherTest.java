package br.com.barberflow.shared;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import br.com.barberflow.shared.crypto.SecretCipher;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import org.junit.jupiter.api.Test;

class SecretCipherTest {

    private static final String KEY = Base64.getEncoder().encodeToString(new byte[32]);

    @Test
    void encryptsAndDecryptsWithTheSameContext() {
        SecretCipher cipher = new SecretCipher(KEY);
        byte[] blob = cipher.encrypt("EAAsegredo123", "ctx-a");
        assertThat(new String(blob, StandardCharsets.ISO_8859_1)).doesNotContain("EAAsegredo123");
        assertThat(cipher.decrypt(blob, "ctx-a")).isEqualTo("EAAsegredo123");
        // IV aleatório: o mesmo texto gera blobs diferentes.
        assertThat(cipher.encrypt("EAAsegredo123", "ctx-a")).isNotEqualTo(blob);
    }

    @Test
    void refusesOtherContextTamperingOrOtherKey() {
        SecretCipher cipher = new SecretCipher(KEY);
        byte[] blob = cipher.encrypt("EAAsegredo123", "ctx-a");
        assertThatThrownBy(() -> cipher.decrypt(blob, "ctx-b")).isInstanceOf(IllegalStateException.class)
                .hasMessageNotContaining("EAAsegredo123");
        byte[] tampered = blob.clone();
        tampered[tampered.length - 1] ^= 1;
        assertThatThrownBy(() -> cipher.decrypt(tampered, "ctx-a")).isInstanceOf(IllegalStateException.class);
        byte[] otherKey = new byte[32];
        otherKey[0] = 1;
        SecretCipher other = new SecretCipher(Base64.getEncoder().encodeToString(otherKey));
        assertThatThrownBy(() -> other.decrypt(blob, "ctx-a")).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void keyIsOptionalButMustBeValid() {
        SecretCipher none = new SecretCipher("");
        assertThat(none.isAvailable()).isFalse();
        assertThatThrownBy(() -> none.encrypt("x", "c")).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new SecretCipher(Base64.getEncoder().encodeToString(new byte[16])))
                .hasMessageContaining("32 bytes");
        assertThatThrownBy(() -> new SecretCipher("não é base64!")).hasMessageContaining("Base64");
    }

    @Test
    void rotationReadsTheOldKeyAndReencryptsWithTheNewOne() {
        String oldKey = key(7);
        String newKey = key(9);
        byte[] legacy = new SecretCipher(oldKey).encrypt("EAAtoken-antigo", "whatsapp:a");

        SecretCipher rotating = new SecretCipher(newKey, oldKey);
        assertThat(rotating.hasPreviousKey()).isTrue();
        assertThat(rotating.decrypt(legacy, "whatsapp:a")).isEqualTo("EAAtoken-antigo");
        byte[] rotated = rotating.reencrypt(legacy, "whatsapp:a").orElseThrow();
        // Depois da rotação, a chave antiga pode sair.
        assertThat(new SecretCipher(newKey).decrypt(rotated, "whatsapp:a")).isEqualTo("EAAtoken-antigo");
        assertThat(rotating.reencrypt(rotated, "whatsapp:a")).isEmpty();
        // O contexto continua valendo: outra barbearia não abre o valor recifrado.
        assertThatThrownBy(() -> rotating.decrypt(rotated, "whatsapp:b")).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new SecretCipher("", oldKey)).hasMessageContaining("APP_CREDENTIALS_KEY");
        assertThatThrownBy(() -> new SecretCipher(key(1), oldKey).reencrypt(
                new SecretCipher(key(2)).encrypt("x", "c"), "c")).isInstanceOf(IllegalStateException.class);
    }

    private static String key(int seed) {
        byte[] raw = new byte[32];
        java.util.Arrays.fill(raw, (byte) seed);
        return Base64.getEncoder().encodeToString(raw);
    }
}
