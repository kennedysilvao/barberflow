package br.com.barberflow.whatsapp;

import br.com.barberflow.shared.persistence.TenantScopedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Objects;

/**
 * Configuração da Cloud API da Meta de uma barbearia. O access token é gravado
 * criptografado (AES-256-GCM, ver {@code SecretCipher}) e nunca é devolvido pela API.
 */
@Entity
@Table(name = "whatsapp_integrations")
public class WhatsAppIntegration extends TenantScopedEntity {

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private IntegrationStatus status;

    @Enumerated(EnumType.STRING)
    @Column(name = "onboarding_method", nullable = false, length = 20)
    private OnboardingMethod onboardingMethod = OnboardingMethod.MANUAL;

    @Column(name = "phone_number_id", length = 32)
    private String phoneNumberId;

    @Column(name = "business_account_id", length = 32)
    private String businessAccountId;

    @Column(name = "access_token_encrypted")
    private byte[] accessTokenEncrypted;

    @Column(name = "token_updated_at")
    private Instant tokenUpdatedAt;

    @Column(name = "display_phone_number", length = 40)
    private String displayPhoneNumber;

    @Column(name = "verified_name", length = 200)
    private String verifiedName;

    @Column(name = "connected_at")
    private Instant connectedAt;

    @Column(name = "last_validated_at")
    private Instant lastValidatedAt;

    @Column(name = "last_error", length = 300)
    private String lastError;

    protected WhatsAppIntegration() {}

    static WhatsAppIntegration create(String phoneNumberId, String businessAccountId, byte[] token, Instant now) {
        WhatsAppIntegration integration = new WhatsAppIntegration();
        integration.status = IntegrationStatus.DISCONNECTED;
        integration.configure(phoneNumberId, businessAccountId, token, now);
        return integration;
    }

    /**
     * Grava novas credenciais. {@code token} nulo mantém o atual. Trocar o número
     * ou a conta zera os dados verificados: a integração volta a ser validada do zero.
     */
    void configure(String phoneNumberId, String businessAccountId, byte[] token, Instant now) {
        boolean idsChanged = !Objects.equals(this.phoneNumberId, phoneNumberId)
                || !Objects.equals(this.businessAccountId, businessAccountId);
        if (idsChanged) {
            this.displayPhoneNumber = null;
            this.verifiedName = null;
            this.connectedAt = null;
        }
        this.phoneNumberId = phoneNumberId;
        this.businessAccountId = businessAccountId;
        if (token != null) {
            this.accessTokenEncrypted = token;
            this.tokenUpdatedAt = now;
        }
        this.status = IntegrationStatus.PENDING;
        this.lastError = null;
    }

    void markConnected(String displayPhoneNumber, String verifiedName, Instant now) {
        this.status = IntegrationStatus.CONNECTED;
        this.displayPhoneNumber = displayPhoneNumber;
        this.verifiedName = verifiedName;
        if (connectedAt == null) {
            connectedAt = now;
        }
        this.lastValidatedAt = now;
        this.lastError = null;
    }

    void markError(String error, Instant now) {
        this.status = IntegrationStatus.ERROR;
        this.lastError = error;
        this.lastValidatedAt = now;
    }

    /** Troca o valor cifrado pelo mesmo token recifrado com a chave nova (rotação). */
    void replaceEncryptedToken(byte[] reencrypted) {
        this.accessTokenEncrypted = reencrypted;
    }

    /** Apaga as credenciais (o histórico de mensagens é mantido). */
    void disconnect() {
        this.status = IntegrationStatus.DISCONNECTED;
        this.accessTokenEncrypted = null;
        this.tokenUpdatedAt = null;
        this.phoneNumberId = null;
        this.businessAccountId = null;
        this.displayPhoneNumber = null;
        this.verifiedName = null;
        this.connectedAt = null;
        this.lastError = null;
    }

    boolean hasCredentials() {
        return status != IntegrationStatus.DISCONNECTED && accessTokenEncrypted != null;
    }

    /** Já foi validada com estas credenciais: notificações entram na fila (mesmo em erro temporário). */
    boolean acceptsNotifications() {
        return hasCredentials() && connectedAt != null;
    }

    public IntegrationStatus getStatus() { return status; }
    public OnboardingMethod getOnboardingMethod() { return onboardingMethod; }
    public String getPhoneNumberId() { return phoneNumberId; }
    public String getBusinessAccountId() { return businessAccountId; }
    byte[] getAccessTokenEncrypted() { return accessTokenEncrypted; }
    public Instant getTokenUpdatedAt() { return tokenUpdatedAt; }
    public String getDisplayPhoneNumber() { return displayPhoneNumber; }
    public String getVerifiedName() { return verifiedName; }
    public Instant getConnectedAt() { return connectedAt; }
    public Instant getLastValidatedAt() { return lastValidatedAt; }
    public String getLastError() { return lastError; }
}
