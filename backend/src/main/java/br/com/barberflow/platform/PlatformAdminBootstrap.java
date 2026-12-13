package br.com.barberflow.platform;

import br.com.barberflow.audit.AuditService;
import br.com.barberflow.auth.PasswordResetService;
import br.com.barberflow.shared.security.SecureTokens;
import br.com.barberflow.shared.tenancy.SystemAccess;
import br.com.barberflow.shared.tenancy.TenantTransactions;
import br.com.barberflow.shared.validation.Normalize;
import br.com.barberflow.user.User;
import br.com.barberflow.user.UserRepository;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/**
 * Cria o primeiro administrador da plataforma a partir de {@code APP_BOOTSTRAP_ADMIN_EMAIL}.
 * Só cria: se o e-mail já existir, nada muda (nunca promove uma conta existente).
 * A senha não passa por variável de ambiente: o administrador recebe um link para defini-la.
 */
@Component
@SystemAccess("Inicialização da aplicação, antes de existir qualquer sessão.")
public class PlatformAdminBootstrap implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(PlatformAdminBootstrap.class);

    private final String email;
    private final String name;
    private final UserRepository users;
    private final PasswordEncoder passwordEncoder;
    private final PasswordResetService passwords;
    private final AuditService audit;
    private final TenantTransactions tx;

    public PlatformAdminBootstrap(@Value("${app.platform.bootstrap-admin-email:}") String email,
                                  @Value("${app.platform.bootstrap-admin-name:Administrador da plataforma}") String name,
                                  UserRepository users, PasswordEncoder passwordEncoder, PasswordResetService passwords,
                                  AuditService audit, TenantTransactions tx) {
        this.email = Normalize.email(email);
        this.name = Normalize.text(name);
        this.users = users;
        this.passwordEncoder = passwordEncoder;
        this.passwords = passwords;
        this.audit = audit;
        this.tx = tx;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (email == null || email.isBlank()) {
            return;
        }
        Optional<UUID> created = tx.inSystem(() -> {
            Optional<User> existing = users.findByEmail(email);
            if (existing.isPresent()) {
                if (!existing.get().isSuperAdmin()) {
                    log.warn("APP_BOOTSTRAP_ADMIN_EMAIL pertence a uma conta que não é de administrador; nada foi alterado.");
                }
                return Optional.<UUID>empty();
            }
            User admin = users.save(User.superAdmin(email, passwordEncoder.encode(SecureTokens.newToken()),
                    name == null ? "Administrador da plataforma" : name));
            audit.recordFor(null, null, "PLATFORM_ADMIN_BOOTSTRAPPED", "user", admin.getId(), null);
            return Optional.of(admin.getId());
        });
        created.ifPresent(id -> {
            passwords.sendPlatformAdminAccess(id);
            log.info("Administrador da plataforma criado; link para definir a senha enviado por e-mail.");
        });
    }
}
