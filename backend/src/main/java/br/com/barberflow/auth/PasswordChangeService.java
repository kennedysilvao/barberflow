package br.com.barberflow.auth;

import br.com.barberflow.audit.AuditService;
import br.com.barberflow.auth.security.UserSessions;
import br.com.barberflow.shared.error.ApiException;
import br.com.barberflow.shared.security.AuthenticatedUser;
import br.com.barberflow.shared.security.CurrentUser;
import br.com.barberflow.user.User;
import br.com.barberflow.user.UserRepository;
import java.time.Clock;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/** Troca de senha pelo próprio usuário autenticado. Encerra as demais sessões dele. */
@Service
public class PasswordChangeService {

    private final TransactionTemplate transaction;
    private final UserRepository users;
    private final PasswordEncoder passwordEncoder;
    private final UserSessions userSessions;
    private final AuditService audit;
    private final Clock clock;

    public PasswordChangeService(TransactionTemplate transaction, UserRepository users,
                                 PasswordEncoder passwordEncoder, UserSessions userSessions,
                                 AuditService audit, Clock clock) {
        this.transaction = transaction;
        this.users = users;
        this.passwordEncoder = passwordEncoder;
        this.userSessions = userSessions;
        this.audit = audit;
        this.clock = clock;
    }

    public void change(String currentPassword, String newPassword, String currentSessionId) {
        AuthenticatedUser me = CurrentUser.require();
        transaction.executeWithoutResult(status -> {
            User user = users.findById(me.userId()).orElseThrow(() -> ApiException.notFound("Usuário"));
            if (!passwordEncoder.matches(currentPassword, user.getPasswordHash())) {
                throw ApiException.unprocessable("INVALID_CURRENT_PASSWORD", "A senha atual está incorreta.");
            }
            PasswordPolicy.validate(newPassword, user.getEmail());
            if (passwordEncoder.matches(newPassword, user.getPasswordHash())) {
                throw ApiException.unprocessable("SAME_PASSWORD", "A nova senha deve ser diferente da atual.");
            }
            user.changePassword(passwordEncoder.encode(newPassword), clock.instant());
            audit.record("PASSWORD_CHANGED", "user", user.getId(), null);
        });
        userSessions.invalidateAll(me.userId(), currentSessionId);
    }
}
