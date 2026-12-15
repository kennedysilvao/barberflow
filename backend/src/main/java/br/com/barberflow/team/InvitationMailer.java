package br.com.barberflow.team;

import br.com.barberflow.shared.mail.EmailSender;
import br.com.barberflow.user.TenantRole;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** Monta e envia o e-mail de convite. O link carrega o token bruto, que nunca é registrado em log. */
@Component
class InvitationMailer {

    /** Dados do e-mail, preparados dentro da transação e enviados depois do commit. */
    record InvitationMail(String to, String fullName, String tenantName, String inviterName, TenantRole role,
                          String rawToken) {}

    private final EmailSender sender;
    private final String frontendUrl;
    private final Duration ttl;

    InvitationMailer(EmailSender sender, @Value("${app.frontend-url}") String frontendUrl, TeamProperties props) {
        this.sender = sender;
        this.frontendUrl = frontendUrl;
        this.ttl = props.invitationTtl();
    }

    void send(InvitationMail m) {
        String role = m.role() == TenantRole.MANAGER ? "gerente" : "barbeiro(a)";
        sender.send(new EmailSender.EmailMessage(m.to(),
                "Convite para a equipe da " + m.tenantName() + " no BarblyDigital",
                """
                Olá, %s.

                %s convidou você para acessar o painel da %s no BarblyDigital como %s.
                Para aceitar e criar sua senha, acesse o link abaixo (válido por %d dias):

                %s/convite?token=%s

                Se você não esperava este convite, ignore este e-mail.
                """.formatted(m.fullName(), m.inviterName(), m.tenantName(), role, ttl.toDays(), frontendUrl,
                        m.rawToken())));
    }
}
