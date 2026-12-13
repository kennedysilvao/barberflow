package br.com.barberflow.whatsapp;

import br.com.barberflow.shared.tenancy.SystemAccess;
import br.com.barberflow.shared.tenancy.TenantTransactions;
import java.time.Instant;
import java.util.Collection;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/**
 * Consultas que atravessam barbearias: identificar o tenant de um webhook pelo
 * número, listar quem recebe lembretes e montar o painel da plataforma.
 * Devolve apenas IDs e dados não sensíveis (nunca o token).
 */
@Component
@SystemAccess("Webhooks da Meta e processos em segundo plano não têm sessão; o tenant vem do número cadastrado.")
public class WhatsAppDirectory {

    /** Resumo da integração para o painel da plataforma. */
    public record IntegrationSummary(IntegrationStatus status, String displayPhoneNumber, String lastError,
                                     Instant lastValidatedAt) {}

    private final WhatsAppIntegrationRepository integrations;
    private final WhatsAppMessageRepository messages;
    private final TenantTransactions tx;

    public WhatsAppDirectory(WhatsAppIntegrationRepository integrations, WhatsAppMessageRepository messages,
                             TenantTransactions tx) {
        this.integrations = integrations;
        this.messages = messages;
        this.tx = tx;
    }

    public Optional<UUID> tenantForPhoneNumber(String phoneNumberId) {
        if (phoneNumberId == null || !phoneNumberId.matches("[0-9]{5,32}")) {
            return Optional.empty();
        }
        return tx.inSystem(() -> integrations.findByPhoneNumberId(phoneNumberId)
                .filter(WhatsAppIntegration::hasCredentials)
                .map(WhatsAppIntegration::getTenantId));
    }

    /** Barbearias com integração já validada (candidatas a lembretes). */
    public List<UUID> tenantsAcceptingNotifications() {
        return tx.inSystem(() -> integrations.findAllByStatusInAndConnectedAtIsNotNull(
                        EnumSet.of(IntegrationStatus.CONNECTED, IntegrationStatus.ERROR, IntegrationStatus.PENDING))
                .stream().map(WhatsAppIntegration::getTenantId).toList());
    }

    public Map<UUID, IntegrationSummary> summaries(Collection<UUID> tenantIds) {
        if (tenantIds.isEmpty()) {
            return Map.of();
        }
        return tx.inSystem(() -> integrations.findAllByTenantIdIn(tenantIds).stream()
                .collect(Collectors.toMap(WhatsAppIntegration::getTenantId,
                        i -> new IntegrationSummary(i.getStatus(), i.getDisplayPhoneNumber(), i.getLastError(),
                                i.getLastValidatedAt()),
                        (a, b) -> a)));
    }

    /** Totais para os indicadores da plataforma. */
    public record PlatformTotals(Map<IntegrationStatus, Long> integrations, long failures) {}

    public PlatformTotals totals(Instant failuresSince) {
        return tx.inSystem(() -> {
            Map<IntegrationStatus, Long> byStatus = new java.util.EnumMap<>(IntegrationStatus.class);
            for (IntegrationStatus s : IntegrationStatus.values()) {
                byStatus.put(s, integrations.countByStatus(s));
            }
            return new PlatformTotals(byStatus, messages.countByStatusInAndCreatedAtGreaterThanEqual(
                    EnumSet.of(MessageStatus.ERROR, MessageStatus.FAILED), failuresSince));
        });
    }

    /** Mensagens com falha desde {@code since}, por barbearia. */
    public Map<UUID, Long> failureCounts(Collection<UUID> tenantIds, Instant since) {
        if (tenantIds.isEmpty()) {
            return Map.of();
        }
        return tx.inSystem(() -> {
            Map<UUID, Long> counts = new HashMap<>();
            for (Object[] row : messages.countByTenant(EnumSet.of(MessageStatus.ERROR, MessageStatus.FAILED),
                    since, tenantIds)) {
                counts.put((UUID) row[0], ((Number) row[1]).longValue());
            }
            return counts;
        });
    }
}
