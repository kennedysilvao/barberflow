package br.com.barberflow.whatsapp;

import java.time.Duration;
import java.time.Instant;

/**
 * Regra da janela de atendimento da Meta: mensagem de texto livre só pode ser
 * enviada até 24 h depois da última mensagem recebida do cliente. Fora da janela,
 * somente modelos aprovados.
 *
 * <p>O BarberFlow envia apenas modelos aprovados (permitidos a qualquer momento).
 * Esta regra protege qualquer envio futuro de texto livre e é exibida ao usuário.
 */
public final class ConversationWindow {

    public static final Duration LENGTH = Duration.ofHours(24);

    private ConversationWindow() {}

    public static boolean isOpen(Instant lastInbound, Instant now) {
        return lastInbound != null && !now.isBefore(lastInbound) && now.isBefore(lastInbound.plus(LENGTH));
    }

    /** Modelos aprovados podem ser enviados sempre; texto livre só com a janela aberta. */
    public static boolean allows(boolean template, Instant lastInbound, Instant now) {
        return template || isOpen(lastInbound, now);
    }
}
