package br.com.barberflow.privacy;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * LGPD: limites do pedido de exclusão pelo link do cliente e prazos da política de
 * retenção (o que é apagado automaticamente e quando). Ver docs/security.md.
 *
 * @param requestsPerIp      pedidos de exclusão aceitos por IP na janela
 * @param requestWindow      janela do limite acima
 * @param retentionEnabled   liga a limpeza diária
 * @param whatsappMessages   registros de envio (status, modelo; sem texto nem telefone)
 * @param conversations      número e horário da última mensagem recebida do cliente
 * @param finishedOutbox     itens já processados da fila de notificações
 * @param expiredTokens      links de redefinição de senha e convites, após vencerem
 * @param auditLogs          auditoria e solicitações de exclusão já resolvidas
 */
@ConfigurationProperties("app.privacy")
public record PrivacyProperties(int requestsPerIp, Duration requestWindow, boolean retentionEnabled,
                                Duration whatsappMessages, Duration conversations, Duration finishedOutbox,
                                Duration expiredTokens, Duration auditLogs) {

    public PrivacyProperties {
        requestsPerIp = requestsPerIp > 0 ? requestsPerIp : 10;
        requestWindow = positive(requestWindow, Duration.ofHours(1));
        whatsappMessages = positive(whatsappMessages, Duration.ofDays(365));
        conversations = positive(conversations, Duration.ofDays(30));
        finishedOutbox = positive(finishedOutbox, Duration.ofDays(90));
        expiredTokens = positive(expiredTokens, Duration.ofDays(30));
        auditLogs = positive(auditLogs, Duration.ofDays(5 * 365));
    }

    private static Duration positive(Duration value, Duration fallback) {
        return value == null || value.isZero() || value.isNegative() ? fallback : value;
    }
}
