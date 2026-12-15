package br.com.barberflow.shared.mail;

/**
 * O servidor de e-mail não aceitou a mensagem. {@code permanent}: repetir não
 * adianta (endereço inválido ou recusado); caso contrário, a falha é temporária
 * (servidor fora do ar, tempo esgotado, autenticação).
 */
public class EmailDeliveryException extends RuntimeException {

    private final boolean permanent;

    public EmailDeliveryException(String message, boolean permanent, Throwable cause) {
        super(message, cause);
        this.permanent = permanent;
    }

    public boolean isPermanent() {
        return permanent;
    }
}
