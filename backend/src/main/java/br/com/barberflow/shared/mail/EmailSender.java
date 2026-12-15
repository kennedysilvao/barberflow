package br.com.barberflow.shared.mail;

/** Porta de envio de e-mails transacionais (recuperação de senha, notificações de agendamento etc.). */
public interface EmailSender {

    /** Envia sem informar falhas ao chamador (só registra em log). Para e-mails avulsos. */
    void send(EmailMessage message);

    /**
     * Envia e informa a falha ao chamador, para quem precisa decidir se tenta de novo
     * (a fila de notificações).
     *
     * @throws EmailDeliveryException se o servidor de e-mail não aceitou a mensagem
     */
    void deliver(EmailMessage message);

    record EmailMessage(String to, String subject, String textBody) {
        @Override
        public String toString() {
            return "EmailMessage[" + subject + "]"; // sem destinatário nem corpo (dados pessoais, tokens)
        }
    }
}
