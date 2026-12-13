package br.com.barberflow.tenant;

import br.com.barberflow.shared.persistence.BaseEntity;
import br.com.barberflow.shared.persistence.GlobalEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/**
 * A barbearia (tenant). A tabela é protegida por RLS ({@code id = app.tenant_id}),
 * mas não usa {@code @TenantId} porque o próprio ID é o tenant.
 */
@Entity
@Table(name = "tenants")
@GlobalEntity("A própria barbearia; isolada por RLS (id = tenant atual) e acessada sempre pelo ID do contexto.")
public class Tenant extends BaseEntity {

    @Column(nullable = false, length = 50)
    private String slug;

    @Column(name = "trade_name", nullable = false, length = 120)
    private String tradeName;

    @Column(name = "legal_name", length = 160)
    private String legalName;

    @Column(length = 14)
    private String cnpj;

    @Column(length = 20)
    private String phone;

    @Column(length = 20)
    private String whatsapp;

    @Column(length = 254)
    private String email;

    @Column(name = "address_street", length = 160)
    private String addressStreet;

    @Column(name = "address_number", length = 20)
    private String addressNumber;

    @Column(name = "address_complement", length = 80)
    private String addressComplement;

    @Column(name = "address_district", length = 80)
    private String addressDistrict;

    @Column(length = 80)
    private String city;

    @Column(length = 2)
    private String state;

    @Column(name = "postal_code", length = 8)
    private String postalCode;

    @Column(name = "logo_media_id")
    private UUID logoMediaId;

    @Column(length = 1000)
    private String description;

    @Column(nullable = false, length = 64)
    private String timezone = "America/Sao_Paulo";

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private TenantStatus status = TenantStatus.ACTIVE;

    @Column(name = "status_reason", length = 300)
    private String statusReason;

    @Column(name = "status_changed_at")
    private Instant statusChangedAt;

    protected Tenant() {}

    public Tenant(String slug, String tradeName, String phone) {
        this.slug = slug;
        this.tradeName = tradeName;
        this.phone = phone;
    }

    public void updateProfile(TenantProfile p) {
        this.tradeName = p.tradeName();
        this.legalName = p.legalName();
        this.cnpj = p.cnpj();
        this.phone = p.phone();
        this.whatsapp = p.whatsapp();
        this.email = p.email();
        this.addressStreet = p.addressStreet();
        this.addressNumber = p.addressNumber();
        this.addressComplement = p.addressComplement();
        this.addressDistrict = p.addressDistrict();
        this.city = p.city();
        this.state = p.state();
        this.postalCode = p.postalCode();
        this.description = p.description();
    }

    public void changeTimezone(String timezone) {
        this.timezone = timezone;
    }

    /** @return o ID da imagem anterior (para remoção), ou nulo. */
    public UUID replaceLogo(UUID mediaId) {
        UUID previous = this.logoMediaId;
        this.logoMediaId = mediaId;
        return previous;
    }

    /** Bloqueio ou reativação pela plataforma. O motivo é interno (não aparece para a barbearia). */
    public void changeStatus(TenantStatus status, String reason, Instant now) {
        this.status = status;
        this.statusReason = reason;
        this.statusChangedAt = now;
    }

    public boolean isActive() {
        return status == TenantStatus.ACTIVE;
    }

    public String getSlug() { return slug; }
    public String getTradeName() { return tradeName; }
    public String getLegalName() { return legalName; }
    public String getCnpj() { return cnpj; }
    public String getPhone() { return phone; }
    public String getWhatsapp() { return whatsapp; }
    public String getEmail() { return email; }
    public String getAddressStreet() { return addressStreet; }
    public String getAddressNumber() { return addressNumber; }
    public String getAddressComplement() { return addressComplement; }
    public String getAddressDistrict() { return addressDistrict; }
    public String getCity() { return city; }
    public String getState() { return state; }
    public String getPostalCode() { return postalCode; }
    public UUID getLogoMediaId() { return logoMediaId; }
    public String getDescription() { return description; }
    public String getTimezone() { return timezone; }
    public TenantStatus getStatus() { return status; }
    public String getStatusReason() { return statusReason; }
    public Instant getStatusChangedAt() { return statusChangedAt; }
}
