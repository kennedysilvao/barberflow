package br.com.barberflow.whatsapp;

import br.com.barberflow.shared.crypto.SecretCipher;
import br.com.barberflow.shared.tenancy.SystemAccess;
import br.com.barberflow.shared.tenancy.TenantTransactions;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * Rotação da chave de credenciais: com {@code APP_CREDENTIALS_KEY_PREVIOUS}
 * definida, recifra na inicialização os tokens gravados com a chave antiga.
 * Idempotente (valores já na chave nova ficam como estão). Não registra tokens.
 */
@Component
@SystemAccess("Recifra os tokens de todas as barbearias ao trocar a chave; roda na inicialização, sem sessão.")
public class CredentialKeyRotation implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(CredentialKeyRotation.class);

    private final WhatsAppIntegrationRepository integrations;
    private final SecretCipher cipher;
    private final TenantTransactions tx;

    public CredentialKeyRotation(WhatsAppIntegrationRepository integrations, SecretCipher cipher,
                                 TenantTransactions tx) {
        this.integrations = integrations;
        this.cipher = cipher;
        this.tx = tx;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (cipher.hasPreviousKey()) {
            int count = rotate();
            log.info("Rotação da chave de credenciais: {} token(s) recifrado(s) com a chave nova.", count);
        }
    }

    /** @return quantos tokens foram recifrados. */
    public int rotate() {
        return tx.inSystem(() -> {
            int rotated = 0;
            for (WhatsAppIntegration i : integrations.findAllByAccessTokenEncryptedIsNotNull()) {
                try {
                    var reencrypted = cipher.reencrypt(i.getAccessTokenEncrypted(),
                            WhatsAppConnector.tokenContext(i.getTenantId()));
                    if (reencrypted.isPresent()) {
                        i.replaceEncryptedToken(reencrypted.get());
                        rotated++;
                    }
                } catch (IllegalStateException e) {
                    // Nenhuma das chaves abre: a barbearia precisará informar o token de novo.
                    log.warn("Token do WhatsApp da barbearia {} não abre com nenhuma das chaves.", i.getTenantId());
                }
            }
            return rotated;
        });
    }
}
