package br.com.barberflow.customer;

import br.com.barberflow.shared.persistence.TenantScopedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;

/**
 * Cliente da barbearia (não tem conta de acesso). Único por telefone dentro da
 * barbearia. Guarda apenas o necessário para o atendimento (LGPD).
 */
@Entity
@Table(name = "customers")
public class Customer extends TenantScopedEntity {

    @Column(nullable = false, length = 120)
    private String name;

    @Column(nullable = false, length = 13)
    private String phone;

    @Column(length = 254)
    private String email;

    @Column(name = "birth_date")
    private LocalDate birthDate;

    @Column(length = 1000)
    private String notes;

    @Column(name = "whatsapp_opt_in", nullable = false)
    private boolean whatsappOptIn;

    @Column(name = "whatsapp_opt_in_at")
    private Instant whatsappOptInAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "whatsapp_opt_in_source", length = 20)
    private ConsentSource whatsappOptInSource;

    /** Dados pessoais excluídos a pedido (LGPD). A linha fica só para o histórico. */
    @Column(name = "anonymized_at")
    private Instant anonymizedAt;

    protected Customer() {}

    public Customer(CustomerProfile profile) {
        update(profile);
    }

    public void update(CustomerProfile profile) {
        this.name = profile.name();
        this.phone = profile.phone();
        this.email = profile.email();
        this.birthDate = profile.birthDate();
        this.notes = profile.notes();
    }

    /** Primeiro e-mail do cadastro, informado pelo próprio cliente na página pública. */
    void fillEmail(String email) {
        this.email = email;
    }

    /**
     * Registra a escolha do cliente sobre mensagens de WhatsApp. A data e a origem
     * mudam apenas quando o consentimento é dado; revogar limpa o registro.
     */
    public void setWhatsappConsent(boolean optIn, ConsentSource source, Instant now) {
        if (optIn && !whatsappOptIn) {
            whatsappOptIn = true;
            whatsappOptInAt = now;
            whatsappOptInSource = source;
        } else if (!optIn && whatsappOptIn) {
            whatsappOptIn = false;
            whatsappOptInAt = null;
            whatsappOptInSource = null;
        }
    }

    /** Nome exibido no histórico depois da exclusão dos dados. */
    public static final String ANONYMIZED_NAME = "Cliente removido";

    /**
     * Exclui os dados pessoais (LGPD): nome genérico, sem contato, observações nem
     * consentimento. Irreversível. Agendamentos continuam apontando para esta linha.
     */
    void anonymize(Instant now) {
        this.name = ANONYMIZED_NAME;
        this.phone = null;
        this.email = null;
        this.birthDate = null;
        this.notes = null;
        this.whatsappOptIn = false;
        this.whatsappOptInAt = null;
        this.whatsappOptInSource = null;
        this.anonymizedAt = now;
    }

    public boolean isAnonymized() { return anonymizedAt != null; }
    public Instant getAnonymizedAt() { return anonymizedAt; }
    public String getName() { return name; }
    public String getPhone() { return phone; }
    public String getEmail() { return email; }
    public LocalDate getBirthDate() { return birthDate; }
    public String getNotes() { return notes; }
    public boolean isWhatsappOptIn() { return whatsappOptIn; }
    public Instant getWhatsappOptInAt() { return whatsappOptInAt; }
    public ConsentSource getWhatsappOptInSource() { return whatsappOptInSource; }
}
