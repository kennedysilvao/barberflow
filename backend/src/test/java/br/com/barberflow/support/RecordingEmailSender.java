package br.com.barberflow.support;

import br.com.barberflow.shared.mail.EmailSender;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;

/** Substitui o SMTP nos testes, guardando as mensagens enviadas. */
public class RecordingEmailSender implements EmailSender {

    private final List<EmailMessage> sent = new CopyOnWriteArrayList<>();

    @Override
    public void send(EmailMessage message) {
        sent.add(message);
    }

    public Optional<EmailMessage> lastTo(String email) {
        return sent.reversed().stream().filter(m -> m.to().equals(email)).findFirst();
    }

    public long countTo(String email) {
        return sent.stream().filter(m -> m.to().equals(email)).count();
    }
}
