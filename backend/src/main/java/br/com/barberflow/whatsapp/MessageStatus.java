package br.com.barberflow.whatsapp;

/**
 * Situação de uma mensagem.
 * <ul>
 *   <li>{@code ERROR}: a última tentativa falhou e haverá nova tentativa.</li>
 *   <li>{@code ACCEPTED}: aceita pela API da Meta (ainda sem confirmação de envio).</li>
 *   <li>{@code SENT}, {@code DELIVERED}, {@code READ}: informados pelos webhooks.</li>
 *   <li>{@code FAILED}: falha definitiva (na API ou informada por webhook).</li>
 * </ul>
 */
public enum MessageStatus {
    ERROR(0), ACCEPTED(1), SENT(2), DELIVERED(3), READ(4), FAILED(5);

    private final int rank;

    MessageStatus(int rank) {
        this.rank = rank;
    }

    /**
     * Webhooks podem chegar fora de ordem ou repetidos: o status só avança.
     * Uma falha definitiva só não substitui uma leitura confirmada.
     */
    boolean canAdvanceTo(MessageStatus next) {
        if (this == next) {
            return false;
        }
        if (next == FAILED) {
            return this != READ;
        }
        return this != FAILED && next.rank > rank;
    }

    /** Status de entrega informado pela Meta no webhook. */
    static MessageStatus fromWebhook(String value) {
        return switch (value == null ? "" : value) {
            case "sent" -> SENT;
            case "delivered" -> DELIVERED;
            case "read" -> READ;
            case "failed" -> FAILED;
            default -> null;
        };
    }
}
