package br.com.barberflow.auth;

import br.com.barberflow.shared.ratelimit.AttemptLimiter;
import br.com.barberflow.audit.AuditService;
import br.com.barberflow.shared.error.ApiException;
import br.com.barberflow.shared.security.AuthenticatedUser;
import br.com.barberflow.shared.tenancy.SystemAccess;
import br.com.barberflow.shared.tenancy.TenantTransactions;
import br.com.barberflow.shared.validation.Normalize;
import br.com.barberflow.tenant.Tenant;
import br.com.barberflow.tenant.TenantRepository;
import br.com.barberflow.user.TenantUser;
import br.com.barberflow.user.TenantUserRepository;
import br.com.barberflow.user.User;
import br.com.barberflow.user.UserRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

/**
 * Autenticação por e-mail e senha.
 *
 * <p>Proteções: limite de falhas por e-mail e por IP (respostas idênticas para
 * e-mails existentes ou não), bloqueio temporário persistido na conta, e
 * verificação de senha "falsa" quando o e-mail não existe, para não revelar
 * cadastros pelo tempo de resposta.
 */
@Service
@SystemAccess("O login localiza o usuário e seus vínculos antes de existir contexto de tenant.")
public class LoginService {

    private static final String INVALID = "E-mail ou senha inválidos.";
    private static final String TOO_MANY = "Muitas tentativas. Aguarde alguns minutos e tente novamente.";

    private sealed interface Outcome {}
    private record Success(AuthenticatedUser user) implements Outcome {}
    private record BadCredentials() implements Outcome {}
    private record Locked() implements Outcome {}
    private record NoAccess() implements Outcome {}

    private final TenantTransactions tx;
    private final UserRepository users;
    private final TenantUserRepository memberships;
    private final TenantRepository tenants;
    private final PasswordEncoder passwordEncoder;
    private final AttemptLimiter limiter;
    private final AuditService audit;
    private final AuthProperties.Login props;
    private final Clock clock;
    private final String dummyHash;

    public LoginService(TenantTransactions tx, UserRepository users, TenantUserRepository memberships,
                        TenantRepository tenants, PasswordEncoder passwordEncoder, AttemptLimiter limiter,
                        AuditService audit, AuthProperties properties, Clock clock) {
        this.tx = tx;
        this.users = users;
        this.memberships = memberships;
        this.tenants = tenants;
        this.passwordEncoder = passwordEncoder;
        this.limiter = limiter;
        this.audit = audit;
        this.props = properties.login();
        this.clock = clock;
        this.dummyHash = passwordEncoder.encode("barberflow-timing-equalizer");
    }

    public AuthenticatedUser login(String rawEmail, String password, String clientIp) {
        String email = Normalize.email(rawEmail);
        String emailKey = "login:email:" + email;
        String ipKey = "login:ip:" + clientIp;
        if (!limiter.hasCapacity(emailKey, props.maxFailuresPerEmail(), props.window())
                || !limiter.hasCapacity(ipKey, props.maxFailuresPerIp(), props.window())) {
            throw ApiException.tooManyRequests(TOO_MANY);
        }

        // A transação é confirmada mesmo em falha, para persistir o contador de tentativas.
        Outcome outcome = tx.inSystem(() -> attempt(email, password));

        return switch (outcome) {
            case Success s -> {
                limiter.reset(emailKey);
                yield s.user();
            }
            case BadCredentials b -> {
                limiter.tryConsume(emailKey, props.maxFailuresPerEmail(), props.window());
                limiter.tryConsume(ipKey, props.maxFailuresPerIp(), props.window());
                throw ApiException.unauthorized("INVALID_CREDENTIALS", INVALID);
            }
            case Locked l -> throw ApiException.tooManyRequests(TOO_MANY);
            case NoAccess n -> throw ApiException.forbidden("ACCOUNT_UNAVAILABLE",
                    "O acesso a esta conta está indisponível. Entre em contato com o suporte.");
        };
    }

    private Outcome attempt(String email, String password) {
        Instant now = clock.instant();
        Optional<User> found = email == null ? Optional.empty() : users.findByEmail(email);
        if (found.isEmpty()) {
            passwordEncoder.matches(password, dummyHash);
            return new BadCredentials();
        }
        User user = found.get();
        if (user.isLocked(now)) {
            return new Locked();
        }
        if (!passwordEncoder.matches(password, user.getPasswordHash())) {
            user.registerFailedLogin(now, props.lockoutThreshold(), props.lockoutDuration());
            return new BadCredentials();
        }
        if (!user.isActive()) {
            return new BadCredentials();
        }
        if (passwordEncoder.upgradeEncoding(user.getPasswordHash())) {
            user.changePassword(passwordEncoder.encode(password), now);
        }

        Optional<TenantUser> membership = memberships.findAllByUserId(user.getId()).stream()
                .filter(TenantUser::isActive)
                .filter(m -> tenants.findById(m.getTenantId()).map(Tenant::isActive).orElse(false))
                .findFirst();
        if (membership.isEmpty() && !user.isSuperAdmin()) {
            return new NoAccess();
        }

        user.registerSuccessfulLogin(now);
        AuthenticatedUser principal = membership
                .map(m -> new AuthenticatedUser(user.getId(), user.getEmail(), user.getFullName(),
                        user.isSuperAdmin(), m.getTenantId(), m.getId(), m.getRole().name()))
                .orElseGet(() -> new AuthenticatedUser(user.getId(), user.getEmail(), user.getFullName(),
                        true, null, null, null));
        audit.recordFor(principal.tenantId(), user.getId(), "LOGIN", "user", user.getId(), null);
        return new Success(principal);
    }
}
