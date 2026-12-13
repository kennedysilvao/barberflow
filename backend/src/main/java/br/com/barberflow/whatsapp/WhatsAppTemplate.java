package br.com.barberflow.whatsapp;

import br.com.barberflow.shared.persistence.TenantScopedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;

/** Nome e idioma do modelo aprovado na Meta para cada finalidade. */
@Entity
@Table(name = "whatsapp_templates")
public class WhatsAppTemplate extends TenantScopedEntity {

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20, updatable = false)
    private TemplatePurpose purpose;

    @Column(nullable = false, length = 512)
    private String name;

    @Column(nullable = false, length = 15)
    private String language;

    /** Status informado pela Meta na última verificação (APPROVED, PENDING, REJECTED...) ou NOT_FOUND. */
    @Column(name = "meta_status", length = 30)
    private String metaStatus;

    @Column(name = "checked_at")
    private Instant checkedAt;

    protected WhatsAppTemplate() {}

    WhatsAppTemplate(TemplatePurpose purpose, String name, String language) {
        this.purpose = purpose;
        this.name = name;
        this.language = language;
    }

    void update(String name, String language) {
        if (!name.equals(this.name) || !language.equals(this.language)) {
            this.name = name;
            this.language = language;
            this.metaStatus = null;
            this.checkedAt = null;
        }
    }

    void recordCheck(String metaStatus, Instant now) {
        this.metaStatus = metaStatus;
        this.checkedAt = now;
    }

    public TemplatePurpose getPurpose() { return purpose; }
    public String getName() { return name; }
    public String getLanguage() { return language; }
    public String getMetaStatus() { return metaStatus; }
    public Instant getCheckedAt() { return checkedAt; }
}
