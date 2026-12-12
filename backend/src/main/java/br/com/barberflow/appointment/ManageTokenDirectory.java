package br.com.barberflow.appointment;

import br.com.barberflow.shared.security.SecureTokens;
import br.com.barberflow.shared.tenancy.SystemAccess;
import br.com.barberflow.shared.tenancy.TenantTransactions;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Localiza o agendamento do link de gestão enviado ao cliente (sem sessão). Só o
 * hash do token é guardado; a busca devolve apenas IDs, e o restante do fluxo
 * roda no contexto do tenant encontrado.
 */
@Component
@SystemAccess("O link de gestão do cliente não tem sessão nem barbearia; o hash do token, único globalmente, identifica o agendamento.")
public class ManageTokenDirectory {

    public record Located(UUID tenantId, UUID appointmentId) {}

    private static final int MAX_TOKEN_LENGTH = 100;

    private final AppointmentRepository appointments;
    private final TenantTransactions tx;

    public ManageTokenDirectory(AppointmentRepository appointments, TenantTransactions tx) {
        this.appointments = appointments;
        this.tx = tx;
    }

    public Optional<Located> find(String token) {
        if (token == null || token.isBlank() || token.length() > MAX_TOKEN_LENGTH) {
            return Optional.empty();
        }
        byte[] hash = SecureTokens.sha256(token.trim());
        return tx.inSystem(() -> appointments.findByManageTokenHash(hash)
                .map(a -> new Located(a.getTenantId(), a.getId())));
    }
}
