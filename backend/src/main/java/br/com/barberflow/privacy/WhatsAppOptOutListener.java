package br.com.barberflow.privacy;

import br.com.barberflow.audit.AuditService;
import br.com.barberflow.customer.CustomerService;
import br.com.barberflow.whatsapp.WhatsAppOptOutReceived;
import java.util.Map;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Revogação do consentimento pelo próprio cliente: responder "SAIR" (ou "PARAR")
 * no WhatsApp desliga as mensagens dele na barbearia dona do número. Roda na
 * transação do webhook, no contexto dessa barbearia. Mensagens já na fila são
 * descartadas no envio (o dispatcher confere o consentimento).
 */
@Component
public class WhatsAppOptOutListener {

    private final CustomerService customers;
    private final AuditService audit;

    public WhatsAppOptOutListener(CustomerService customers, AuditService audit) {
        this.customers = customers;
        this.audit = audit;
    }

    @EventListener
    public void on(WhatsAppOptOutReceived event) {
        customers.revokeWhatsappConsent(event.phone()).ifPresent(c ->
                audit.record("CUSTOMER_CONSENT_REVOKED", "customer", c.getId(), Map.of("source", "WHATSAPP")));
    }
}
