package br.com.barberflow.customer;

import br.com.barberflow.shared.persistence.TenantScopedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;

/**
 * Cliente da barbearia (não tem conta de acesso). O e-mail, quando informado, é
 * único dentro da barbearia e identifica o cliente no agendamento online; o
 * telefone serve apenas para contato. Guarda apenas o necessário para o
 * atendimento (LGPD).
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

    /** Nome exibido no histórico depois da exclusão dos dados. */
    public static final String ANONYMIZED_NAME = "Cliente removido";

    /**
     * Exclui os dados pessoais (LGPD): nome genérico, sem contato nem observações.
     * Irreversível. Agendamentos continuam apontando para esta linha.
     */
    void anonymize(Instant now) {
        this.name = ANONYMIZED_NAME;
        this.phone = null;
        this.email = null;
        this.birthDate = null;
        this.notes = null;
        this.anonymizedAt = now;
    }

    public boolean isAnonymized() { return anonymizedAt != null; }
    public Instant getAnonymizedAt() { return anonymizedAt; }
    public String getName() { return name; }
    public String getPhone() { return phone; }
    public String getEmail() { return email; }
    public LocalDate getBirthDate() { return birthDate; }
    public String getNotes() { return notes; }
}
