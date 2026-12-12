package br.com.barberflow.auth;

import br.com.barberflow.audit.AuditService;
import br.com.barberflow.shared.error.ApiException;
import br.com.barberflow.shared.security.AuthenticatedUser;
import br.com.barberflow.shared.tenancy.SystemAccess;
import br.com.barberflow.shared.tenancy.TenantTransactions;
import br.com.barberflow.shared.validation.Normalize;
import br.com.barberflow.tenant.SlugPolicy;
import br.com.barberflow.tenant.Tenant;
import br.com.barberflow.tenant.TenantRepository;
import br.com.barberflow.tenant.TenantSettings;
import br.com.barberflow.tenant.TenantSettingsRepository;
import br.com.barberflow.user.TenantRole;
import br.com.barberflow.user.TenantUser;
import br.com.barberflow.user.TenantUserRepository;
import br.com.barberflow.user.User;
import br.com.barberflow.user.UserRepository;
import java.util.Map;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

/** Cadastro inicial: cria a barbearia, suas configurações padrão e o usuário proprietário. */
@Service
@SystemAccess("Cria um novo tenant; ainda não existe contexto de tenant para a operação.")
public class RegistrationService {

    public record RegistrationCommand(String barbershopName, String slug, String phone,
                                      String ownerName, String email, String password) {}

    private final TenantTransactions tx;
    private final TenantRepository tenants;
    private final TenantSettingsRepository settings;
    private final UserRepository users;
    private final TenantUserRepository memberships;
    private final PasswordEncoder passwordEncoder;
    private final AuditService audit;

    public RegistrationService(TenantTransactions tx, TenantRepository tenants, TenantSettingsRepository settings,
                               UserRepository users, TenantUserRepository memberships,
                               PasswordEncoder passwordEncoder, AuditService audit) {
        this.tx = tx;
        this.tenants = tenants;
        this.settings = settings;
        this.users = users;
        this.memberships = memberships;
        this.passwordEncoder = passwordEncoder;
        this.audit = audit;
    }

    public AuthenticatedUser register(RegistrationCommand cmd) {
        String slug = SlugPolicy.normalize(cmd.slug());
        if (!SlugPolicy.isValid(slug)) {
            throw ApiException.unprocessable("INVALID_SLUG",
                    "Endereço inválido. Use de 3 a 50 letras minúsculas, números ou hífens.");
        }
        String email = Normalize.email(cmd.email());
        PasswordPolicy.validate(cmd.password(), email);
        String passwordHash = passwordEncoder.encode(cmd.password());

        return tx.inSystem(() -> {
            if (tenants.existsBySlug(slug)) {
                throw ApiException.conflict("SLUG_TAKEN", "Este endereço já está em uso. Escolha outro.");
            }
            if (users.existsByEmail(email)) {
                throw ApiException.conflict("EMAIL_TAKEN", "Já existe uma conta com este e-mail.");
            }
            Tenant tenant = tenants.save(new Tenant(slug, Normalize.text(cmd.barbershopName()),
                    Normalize.text(cmd.phone())));
            settings.save(new TenantSettings(tenant.getId()));
            User owner = users.save(new User(email, passwordHash, Normalize.text(cmd.ownerName())));
            TenantUser membership = memberships.save(new TenantUser(tenant.getId(), owner, TenantRole.OWNER));
            audit.recordFor(tenant.getId(), owner.getId(), "TENANT_REGISTERED", "tenant", tenant.getId(),
                    Map.of("slug", slug));
            return new AuthenticatedUser(owner.getId(), owner.getEmail(), owner.getFullName(), false,
                    tenant.getId(), membership.getId(), TenantRole.OWNER.name());
        });
    }
}
