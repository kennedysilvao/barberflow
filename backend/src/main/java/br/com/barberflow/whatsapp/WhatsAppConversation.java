package br.com.barberflow.whatsapp;

import br.com.barberflow.shared.persistence.TenantScopedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Instant;

/** Última mensagem recebida de um contato (só o horário; o conteúdo não é guardado). */
@Entity
@Table(name = "whatsapp_conversations")
public class WhatsAppConversation extends TenantScopedEntity {

    @Column(nullable = false, length = 15, updatable = false)
    private String phone;

    @Column(name = "last_inbound_at", nullable = false)
    private Instant lastInboundAt;

    protected WhatsAppConversation() {}

    WhatsAppConversation(String phone, Instant at) {
        this.phone = phone;
        this.lastInboundAt = at;
    }

    void inbound(Instant at) {
        if (at.isAfter(lastInboundAt)) {
            lastInboundAt = at;
        }
    }

    public String getPhone() { return phone; }
    public Instant getLastInboundAt() { return lastInboundAt; }
}
