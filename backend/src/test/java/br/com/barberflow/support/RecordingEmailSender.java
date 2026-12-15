package br.com.barberflow.support;

import br.com.barberflow.shared.mail.EmailDeliveryException;
import br.com.barberflow.shared.mail.EmailSender;
import java.util.List;
import java.util.Optional;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Substitui o SMTP nos testes, guardando as mensagens aceitas. Falhas podem ser
 * programadas por destinatário ({@link #failNext}); cada tentativa consome uma.
 */
public class RecordingEmailSender implements EmailSender {

    private final List<EmailMessage> sent = new CopyOnWriteArrayList<>();
    private final List<EmailMessage> attempts = new CopyOnWriteArrayList<>();
    private final java.util.Map<String, Queue<EmailDeliveryException>> failures =
            new java.util.concurrent.ConcurrentHashMap<>();

    @Override
    public void send(EmailMessage message) {
        try {
            deliver(message);
        } catch (EmailDeliveryException ignored) {
            // como o SMTP real: e-mails avulsos não propagam a falha
        }
    }

    @Override
    public void deliver(EmailMessage message) {
        attempts.add(message);
        Queue<EmailDeliveryException> queue = failures.get(message.to());
        EmailDeliveryException failure = queue == null ? null : queue.poll();
        if (failure != null) {
            throw failure;
        }
        sent.add(message);
    }

    /** As próximas tentativas para {@code email} falham, na ordem dada. */
    public void failNext(String email, EmailDeliveryException... next) {
        failures.computeIfAbsent(email, k -> new ConcurrentLinkedQueue<>()).addAll(List.of(next));
    }

    public static EmailDeliveryException temporary() {
        return new EmailDeliveryException("Servidor de e-mail indisponível", false, null);
    }

    public static EmailDeliveryException permanent() {
        return new EmailDeliveryException("Endereço de e-mail inválido ou recusado", true, null);
    }

    public Optional<EmailMessage> lastTo(String email) {
        return sent.reversed().stream().filter(m -> m.to().equals(email)).findFirst();
    }

    public List<EmailMessage> allTo(String email) {
        return sent.stream().filter(m -> m.to().equals(email)).toList();
    }

    public long countTo(String email) {
        return sent.stream().filter(m -> m.to().equals(email)).count();
    }

    /** Tentativas de envio (aceitas ou não). */
    public long attemptsTo(String email) {
        return attempts.stream().filter(m -> m.to().equals(email)).count();
    }
}
