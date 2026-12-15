package br.com.barberflow.notification;

import br.com.barberflow.shared.mail.EmailSender.EmailMessage;
import br.com.barberflow.tenant.Tenant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Monta o e-mail de cada tipo de notificação com os dados ATUAIS do agendamento.
 * Texto simples, em português, sem dados além do necessário para o atendimento.
 */
@Component
class NotificationMailer {

    /** Dados do agendamento usados no e-mail. */
    record Details(String customerName, String serviceName, String barberName, java.time.Instant startsAt,
                   ZoneId zone) {}

    private static final Locale PT_BR = Locale.forLanguageTag("pt-BR");
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("EEEE, dd/MM/yyyy", PT_BR);
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");

    private final String frontendUrl;

    NotificationMailer(@Value("${app.frontend-url}") String frontendUrl) {
        this.frontendUrl = frontendUrl;
    }

    EmailMessage build(NotificationKind kind, String to, Tenant tenant, Details d) {
        String shop = oneLine(tenant.getTradeName());
        String subject = switch (kind) {
            case CONFIRMATION -> "Agendamento confirmado na " + shop;
            case RESCHEDULE -> "Seu agendamento na " + shop + " foi alterado";
            case CANCELLATION -> "Agendamento cancelado na " + shop;
            case REMINDER -> "Lembrete: seu horário na " + shop;
        };
        String intro = switch (kind) {
            case CONFIRMATION -> "Seu horário na " + shop + " está confirmado.";
            case RESCHEDULE -> "Seu horário na " + shop + " foi alterado. Confira os novos dados:";
            case CANCELLATION -> "Seu horário na " + shop + " foi cancelado.";
            case REMINDER -> "Passando para lembrar do seu horário na " + shop + ".";
        };
        ZonedDateTime start = d.startsAt().atZone(d.zone());
        StringBuilder body = new StringBuilder()
                .append("Olá, ").append(firstName(d.customerName())).append(".\n\n")
                .append(intro).append("\n\n")
                .append("Serviço: ").append(oneLine(d.serviceName())).append('\n')
                .append("Data: ").append(start.format(DATE)).append('\n')
                .append("Horário: ").append(start.format(TIME)).append('\n')
                .append("Profissional: ").append(oneLine(d.barberName())).append('\n');
        String address = address(tenant);
        if (!address.isEmpty() && kind != NotificationKind.CANCELLATION) {
            body.append("Endereço: ").append(address).append('\n');
        }
        body.append('\n');
        String contact = contact(tenant);
        if (kind == NotificationKind.CANCELLATION) {
            body.append("Para marcar um novo horário: ").append(frontendUrl).append("/b/").append(tenant.getSlug())
                    .append('\n');
        } else {
            body.append("Precisa cancelar? Use o link de gestão que você recebeu ao agendar")
                    .append(contact.isEmpty() ? "" : " ou fale com a barbearia: " + contact).append(".\n");
        }
        body.append("\nEste é um e-mail automático; por favor, não responda.\n");
        return new EmailMessage(to, subject, body.toString());
    }

    private static String contact(Tenant tenant) {
        String phone = tenant.getWhatsapp() != null ? tenant.getWhatsapp() : tenant.getPhone();
        return oneLine(phone); // texto livre, como a barbearia cadastrou
    }

    private static String address(Tenant t) {
        String street = Stream.of(t.getAddressStreet(), t.getAddressNumber()).filter(NotificationMailer::present)
                .collect(Collectors.joining(", "));
        return Stream.of(street, t.getAddressComplement(), t.getAddressDistrict(),
                        Stream.of(t.getCity(), t.getState()).filter(NotificationMailer::present)
                                .collect(Collectors.joining("/")))
                .filter(NotificationMailer::present).map(NotificationMailer::oneLine)
                .collect(Collectors.joining(" - "));
    }

    static String firstName(String name) {
        String trimmed = name == null ? "" : name.trim();
        int space = trimmed.indexOf(' ');
        return space > 0 ? trimmed.substring(0, space) : trimmed;
    }

    /** Sem quebras de linha (evita injeção de cabeçalho no assunto e quebra do texto). */
    static String oneLine(String value) {
        return value == null ? "" : value.replaceAll("\\s+", " ").trim();
    }

    private static boolean present(String value) {
        return value != null && !value.isBlank();
    }
}
