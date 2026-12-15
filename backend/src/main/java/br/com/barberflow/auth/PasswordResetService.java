package br.com.barberflow.auth;

import br.com.barberflow.audit.AuditService;
import br.com.barberflow.auth.security.UserSessions;
import br.com.barberflow.shared.error.ApiException;
import br.com.barberflow.shared.mail.EmailSender;
import br.com.barberflow.shared.ratelimit.AttemptLimiter;
import br.com.barberflow.shared.security.SecureTokens;
import br.com.barberflow.shared.tenancy.SystemAccess;
import br.com.barberflow.shared.tenancy.TenantTransactions;
import br.com.barberflow.shared.validation.Normalize;
import br.com.barberflow.user.User;
import br.com.barberflow.user.UserRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Recuperação de senha por link enviado ao e-mail.
 *
 * <p>O token tem 256 bits aleatórios, uso único e validade curta; apenas seu hash é
 * armazenado. A resposta ao pedido é sempre a mesma, exista ou não a conta.
 * Após a redefinição, todas as sessões do usuário são encerradas.
 */
@Service
@SystemAccess("Usuário não autenticado; o token identifica a conta antes de existir contexto.")
public class PasswordResetService {

    private record ResetMail(String email, String name, String token) {}

    private final TenantTransactions tx;
    private final UserRepository users;
    private final PasswordResetTokenRepository tokens;
    private final PasswordEncoder passwordEncoder;
    private final EmailSender emailSender;
    private final AttemptLimiter limiter;
    private final UserSessions userSessions;
    private final AuditService audit;
    private final AuthProperties.PasswordReset props;
    private final Clock clock;
    private final String frontendUrl;

    public PasswordResetService(TenantTransactions tx, UserRepository users, PasswordResetTokenRepository tokens,
                                PasswordEncoder passwordEncoder, EmailSender emailSender, AttemptLimiter limiter,
                                UserSessions userSessions, AuditService audit, AuthProperties properties,
                                Clock clock, @Value("${app.frontend-url}") String frontendUrl) {
        this.tx = tx;
        this.users = users;
        this.tokens = tokens;
        this.passwordEncoder = passwordEncoder;
        this.emailSender = emailSender;
        this.limiter = limiter;
        this.userSessions = userSessions;
        this.audit = audit;
        this.props = properties.passwordReset();
        this.clock = clock;
        this.frontendUrl = frontendUrl;
    }

    public void requestReset(String rawEmail) {
        String email = Normalize.email(rawEmail);
        if (email == null || !limiter.tryConsume("reset:email:" + email, props.maxRequestsPerEmail(), props.window())) {
            return; // resposta idêntica; nada é revelado
        }
        Optional<ResetMail> mail = tx.inSystem(() -> users.findByEmail(email).filter(User::isActive).map(user -> {
            Instant now = clock.instant();
            tokens.deleteAllByUserId(user.getId());
            String rawToken = SecureTokens.newToken();
            tokens.save(new PasswordResetToken(user.getId(), SecureTokens.sha256(rawToken), now.plus(props.tokenTtl()), now));
            return new ResetMail(user.getEmail(), user.getFullName(), rawToken);
        }));
        mail.ifPresent(m -> emailSender.send(new EmailSender.EmailMessage(m.email(),
                "BarblyDigital — redefinição de senha",
                """
                Olá, %s.

                Recebemos um pedido para redefinir a senha da sua conta no BarblyDigital.
                Para criar uma nova senha, acesse o link abaixo (válido por %d minutos):

                %s/redefinir-senha?token=%s

                Se você não fez este pedido, ignore este e-mail: sua senha continua a mesma.
                """.formatted(m.name(), props.tokenTtl().toMinutes(), frontendUrl, m.token()))));
    }

    /**
     * Primeiro acesso de um proprietário cadastrado pela plataforma: envia o link para
     * definir a senha (mesmo fluxo da redefinição, com validade maior).
     */
    public void sendWelcome(UUID userId, String barbershopName) {
        sendAccessLink(userId, "BarblyDigital — sua barbearia foi cadastrada",
                "A barbearia " + barbershopName + " foi cadastrada no BarblyDigital e você é o(a) proprietário(a) da conta.");
    }

    /** Primeiro acesso do administrador da plataforma criado na inicialização. */
    public void sendPlatformAdminAccess(UUID userId) {
        sendAccessLink(userId, "BarblyDigital — acesso de administrador da plataforma",
                "Uma conta de administrador da plataforma BarblyDigital foi criada para este e-mail.");
    }

    private void sendAccessLink(UUID userId, String subject, String intro) {
        Optional<ResetMail> mail = tx.inSystem(() -> users.findById(userId).filter(User::isActive).map(user -> {
            Instant now = clock.instant();
            tokens.deleteAllByUserId(user.getId());
            String rawToken = SecureTokens.newToken();
            tokens.save(new PasswordResetToken(user.getId(), SecureTokens.sha256(rawToken),
                    now.plus(props.welcomeTokenTtl()), now));
            return new ResetMail(user.getEmail(), user.getFullName(), rawToken);
        }));
        mail.ifPresent(m -> emailSender.send(new EmailSender.EmailMessage(m.email(), subject,
                """
                Olá, %s.

                %s
                Para definir sua senha e acessar o painel, use o link abaixo (válido por %d horas):

                %s/redefinir-senha?token=%s

                Se você não esperava este e-mail, ignore-o.
                """.formatted(m.name(), intro, props.welcomeTokenTtl().toHours(), frontendUrl, m.token()))));
    }

    public void resetPassword(String rawToken, String newPassword) {
        if (rawToken == null || rawToken.isBlank()) {
            throw invalidToken();
        }
        UUID userId = tx.inSystem(() -> {
            Instant now = clock.instant();
            PasswordResetToken token = tokens.findByTokenHash(SecureTokens.sha256(rawToken))
                    .filter(t -> t.isUsable(now))
                    .orElseThrow(PasswordResetService::invalidToken);
            User user = users.findById(token.getUserId()).filter(User::isActive)
                    .orElseThrow(PasswordResetService::invalidToken);
            PasswordPolicy.validate(newPassword, user.getEmail());
            user.changePassword(passwordEncoder.encode(newPassword), now);
            token.markUsed(now);
            audit.recordFor(null, user.getId(), "PASSWORD_RESET", "user", user.getId(), null);
            return user.getId();
        });
        userSessions.invalidateAll(userId, null);
    }

    private static ApiException invalidToken() {
        return ApiException.unprocessable("INVALID_RESET_TOKEN",
                "Link de redefinição inválido ou expirado. Solicite um novo.");
    }

    /** Retenção (contexto de sistema): links de senha vencidos. */
    @Transactional(propagation = Propagation.MANDATORY)
    public int purgeExpiredBefore(Instant cutoff) {
        return tokens.deleteExpiredBefore(cutoff);
    }
}
