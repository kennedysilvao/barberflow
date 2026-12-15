package br.com.barberflow.shared.mail;

import jakarta.mail.SendFailedException;
import jakarta.mail.internet.AddressException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailException;
import org.springframework.mail.MailParseException;
import org.springframework.mail.MailPreparationException;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;

@Component
public class SmtpEmailSender implements EmailSender {

    private static final Logger log = LoggerFactory.getLogger(SmtpEmailSender.class);

    private final JavaMailSender mailSender;
    private final String from;

    public SmtpEmailSender(JavaMailSender mailSender, @Value("${app.mail.from}") String from) {
        this.mailSender = mailSender;
        this.from = from;
    }

    @Override
    public void send(EmailMessage message) {
        try {
            deliver(message);
        } catch (EmailDeliveryException e) {
            // Não registra o destinatário (dado pessoal) nem o corpo (pode conter token).
            log.error("Falha ao enviar e-mail '{}': {}", message.subject(), e.getCause().getClass().getSimpleName());
        }
    }

    @Override
    public void deliver(EmailMessage message) {
        SimpleMailMessage mail = new SimpleMailMessage();
        mail.setFrom(from);
        mail.setTo(message.to());
        mail.setSubject(message.subject());
        mail.setText(message.textBody());
        try {
            mailSender.send(mail);
        } catch (MailException e) {
            boolean permanent = isPermanent(e);
            throw new EmailDeliveryException(permanent ? "Endereço de e-mail inválido ou recusado"
                    : "Servidor de e-mail indisponível", permanent, e);
        }
    }

    /** Endereço malformado ou recusado pelo servidor: repetir não adianta. */
    static boolean isPermanent(MailException e) {
        if (e instanceof MailParseException || e instanceof MailPreparationException) {
            return true;
        }
        if (e instanceof MailSendException send) {
            for (Exception failure : send.getFailedMessages().values()) {
                if (failure instanceof AddressException) {
                    return true;
                }
                if (failure instanceof SendFailedException sfe && sfe.getInvalidAddresses() != null
                        && sfe.getInvalidAddresses().length > 0) {
                    return true;
                }
            }
        }
        return false;
    }
}
