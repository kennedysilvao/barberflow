package br.com.barberflow.shared;

import static org.assertj.core.api.Assertions.assertThat;

import br.com.barberflow.shared.mail.EmailDeliveryException;
import br.com.barberflow.shared.mail.EmailSender.EmailMessage;
import br.com.barberflow.shared.mail.SmtpEmailSender;
import jakarta.mail.MessagingException;
import jakarta.mail.SendFailedException;
import jakarta.mail.internet.InternetAddress;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.mail.MailAuthenticationException;
import org.springframework.mail.MailException;
import org.springframework.mail.MailParseException;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSenderImpl;

/** Falhas definitivas (endereço) não são repetidas; as demais voltam para a fila. */
class SmtpEmailSenderTest {

    private static final EmailMessage MESSAGE = new EmailMessage("cliente@teste.com", "Assunto", "Corpo");

    @Test
    void rejectedOrMalformedAddressesArePermanent() throws Exception {
        SendFailedException rejected = new SendFailedException("550 mailbox unavailable", null, null,
                null, new InternetAddress[] {new InternetAddress("cliente@teste.com")});
        assertThat(deliverFailing(new MailSendException(Map.of(new Object(), rejected))).isPermanent()).isTrue();
        assertThat(deliverFailing(new MailParseException("endereço inválido")).isPermanent()).isTrue();
    }

    @Test
    void serverProblemsAreTemporary() {
        assertThat(deliverFailing(new MailSendException("Connection refused",
                new MessagingException("Couldn't connect to host"))).isPermanent()).isFalse();
        assertThat(deliverFailing(new MailAuthenticationException("535 auth failed")).isPermanent()).isFalse();
    }

    @Test
    void plainSendSwallowsFailures() {
        sender(new MailSendException("down")).send(MESSAGE); // não lança
    }

    private static EmailDeliveryException deliverFailing(MailException failure) {
        SmtpEmailSender sender = sender(failure);
        try {
            sender.deliver(MESSAGE);
        } catch (EmailDeliveryException e) {
            assertThat(e.getCause()).isSameAs(failure);
            return e;
        }
        throw new AssertionError("deveria ter falhado");
    }

    private static SmtpEmailSender sender(MailException failure) {
        JavaMailSenderImpl mail = new JavaMailSenderImpl() {
            @Override
            public void send(SimpleMailMessage message) {
                throw failure;
            }

            @Override
            public void send(SimpleMailMessage... messages) {
                throw failure;
            }
        };
        return new SmtpEmailSender(mail, "BarblyDigital <nao-responda@teste.com>");
    }
}
