package br.com.barberflow.shared.crypto;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Criptografia de credenciais externas (ex.: access token da Meta) com AES-256-GCM.
 *
 * <p>Formato gravado: {@code [versão 1 byte][IV 12 bytes][texto cifrado + tag 16 bytes]}.
 * O "contexto" (ex.: {@code whatsapp:<tenantId>}) entra como dado autenticado (AAD):
 * um valor copiado para a linha de outra barbearia não decifra.
 *
 * <p>A chave vem de {@code APP_CREDENTIALS_KEY} (32 bytes em Base64) e nunca é
 * gravada no banco. Sem chave, a aplicação sobe, mas recusa salvar credenciais.
 */
@Component
public class SecretCipher {

    private static final byte FORMAT_VERSION = 1;
    private static final int IV_BYTES = 12;
    private static final int TAG_BITS = 128;

    private final SecretKey key;
    private final SecureRandom random = new SecureRandom();

    public SecretCipher(@Value("${app.security.credentials-key:}") String base64Key) {
        this.key = parse(base64Key);
    }

    private static SecretKey parse(String base64Key) {
        if (base64Key == null || base64Key.isBlank()) {
            return null;
        }
        byte[] raw;
        try {
            raw = Base64.getDecoder().decode(base64Key.trim());
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("APP_CREDENTIALS_KEY deve estar em Base64.");
        }
        if (raw.length != 32) {
            throw new IllegalStateException("APP_CREDENTIALS_KEY deve ter 32 bytes (256 bits) em Base64.");
        }
        return new SecretKeySpec(raw, "AES");
    }

    public boolean isAvailable() {
        return key != null;
    }

    public byte[] encrypt(String plaintext, String context) {
        requireKey();
        try {
            byte[] iv = new byte[IV_BYTES];
            random.nextBytes(iv);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv));
            cipher.updateAAD(context.getBytes(StandardCharsets.UTF_8));
            byte[] encrypted = cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));
            return ByteBuffer.allocate(1 + IV_BYTES + encrypted.length)
                    .put(FORMAT_VERSION).put(iv).put(encrypted).array();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Falha ao criptografar credencial", e);
        }
    }

    public String decrypt(byte[] blob, String context) {
        requireKey();
        if (blob == null || blob.length < 1 + IV_BYTES + TAG_BITS / 8 || blob[0] != FORMAT_VERSION) {
            throw new IllegalStateException("Credencial criptografada em formato inválido");
        }
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, blob, 1, IV_BYTES));
            cipher.updateAAD(context.getBytes(StandardCharsets.UTF_8));
            byte[] plain = cipher.doFinal(blob, 1 + IV_BYTES, blob.length - 1 - IV_BYTES);
            return new String(plain, StandardCharsets.UTF_8);
        } catch (GeneralSecurityException e) {
            // Chave trocada ou dado adulterado: nunca inclui o conteúdo na mensagem.
            throw new IllegalStateException("Não foi possível decifrar a credencial (chave incorreta ou dado alterado)");
        }
    }

    private void requireKey() {
        if (key == null) {
            throw new IllegalStateException("APP_CREDENTIALS_KEY não configurada");
        }
    }
}
