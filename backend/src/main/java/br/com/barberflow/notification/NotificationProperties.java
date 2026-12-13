package br.com.barberflow.notification;

import java.time.Duration;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Fila de notificações.
 *
 * @param jobsEnabled          liga os processos agendados (desligado nos testes, que os chamam direto)
 * @param batchSize            notificações reservadas por rodada (controla o ritmo de envio à Meta)
 * @param maxAttempts          tentativas de envio antes de desistir
 * @param retryDelays          espera antes de cada nova tentativa (o último valor se repete)
 * @param lease                tempo de reserva; depois disso outra rodada pode retomar a notificação
 * @param notReadyDelay        espera quando a integração está indisponível (não gasta tentativa)
 * @param reminderLateness     atraso máximo aceito para um lembrete (ex.: servidor parado)
 */
@ConfigurationProperties("app.notifications")
public record NotificationProperties(boolean jobsEnabled, int batchSize, int maxAttempts, List<Duration> retryDelays,
                                     Duration lease, Duration notReadyDelay, Duration reminderLateness) {

    Duration retryDelay(int attemptsSoFar) {
        if (retryDelays == null || retryDelays.isEmpty()) {
            return Duration.ofMinutes(5);
        }
        return retryDelays.get(Math.min(Math.max(attemptsSoFar - 1, 0), retryDelays.size() - 1));
    }
}
