package br.com.barberflow.shared.mail;

/** Porta de envio de e-mails transacionais (recuperação de senha etc.). */
public interface EmailSender {

    void send(EmailMessage message);

    record EmailMessage(String to, String subject, String textBody) {}
}
