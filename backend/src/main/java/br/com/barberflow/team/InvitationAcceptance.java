package br.com.barberflow.team;

import br.com.barberflow.audit.AuditService;
import br.com.barberflow.barber.BarberService;
import br.com.barberflow.shared.error.ApiException;
import br.com.barberflow.shared.security.AuthenticatedUser;
import br.com.barberflow.shared.security.SecureTokens;
import br.com.barberflow.shared.tenancy.SystemAccess;
import br.com.barberflow.shared.tenancy.TenantTransactions;
import br.com.barberflow.tenant.Tenant;
import br.com.barberflow.tenant.TenantRepository;
import br.com.barberflow.user.TenantRole;
import br.com.barberflow.user.TenantUser;
import br.com.barberflow.user.TenantUserRepository;
import br.com.barberflow.user.User;
import br.com.barberflow.user.UserRepository;
import java.time.Clock;
import java.time.Instant;
import org.springframework.stereotype.Service;

/**
 * Aceite do convite pela pessoa convidada: cria a conta com a senha que ELA
 * escolheu e o vínculo com a barbearia. O token é a única credencial, por isso a
 * busca acontece antes de existir sessão (contexto de sistema). O tenant vem do
 * convite armazenado, nunca da requisição.
 */
@Service
@SystemAccess("A pessoa convidada ainda não tem sessão; o convite (token) identifica a barbearia.")
public class InvitationAcceptance {

    public record InvitationPreview(String tenantName, String fullName, String email, TenantRole role) {}

    private final TenantTransactions tx;
    private final TeamInvitationRepository invitations;
    private final TenantRepository tenants;
    private final UserRepository users;
    private final TenantUserRepository memberships;
    private final BarberService barbers;
    private final AuditService audit;
    private final Clock clock;

    public InvitationAcceptance(TenantTransactions tx, TeamInvitationRepository invitations, TenantRepository tenants,
                                UserRepository users, TenantUserRepository memberships, BarberService barbers,
                                AuditService audit, Clock clock) {
        this.tx = tx;
        this.invitations = invitations;
        this.tenants = tenants;
        this.users = users;
        this.memberships = memberships;
        this.barbers = barbers;
        this.audit = audit;
        this.clock = clock;
    }

    public InvitationPreview preview(String rawToken) {
        return tx.inSystem(() -> {
            TeamInvitation invitation = usable(rawToken, clock.instant());
            Tenant tenant = activeTenant(invitation);
            return new InvitationPreview(tenant.getTradeName(), invitation.getFullName(), invitation.getEmail(),
                    invitation.getRole());
        });
    }

    /** @param passwordHash senha já validada e com hash */
    public AuthenticatedUser accept(String rawToken, String passwordHash) {
        return tx.inSystem(() -> {
            Instant now = clock.instant();
            TeamInvitation invitation = usable(rawToken, now);
            Tenant tenant = activeTenant(invitation);
            if (users.existsByEmail(invitation.getEmail())) {
                throw ApiException.conflict("EMAIL_TAKEN", "Já existe uma conta com este e-mail. Faça login.");
            }
            User user = users.save(new User(invitation.getEmail(), passwordHash, invitation.getFullName()));
            TenantUser membership = memberships.save(new TenantUser(tenant.getId(), user, invitation.getRole()));
            if (invitation.getBarberId() != null) {
                barbers.linkMemberIfFree(tenant.getId(), invitation.getBarberId(), membership.getId());
            }
            invitation.markAccepted(now);
            user.registerSuccessfulLogin(now);
            audit.recordFor(tenant.getId(), user.getId(), "TEAM_INVITATION_ACCEPTED", "tenant_user",
                    membership.getId(), null);
            return new AuthenticatedUser(user.getId(), user.getEmail(), user.getFullName(), false, tenant.getId(),
                    membership.getId(), invitation.getRole().name());
        });
    }

    private TeamInvitation usable(String rawToken, Instant now) {
        if (rawToken == null || rawToken.isBlank()) {
            throw invalid();
        }
        return invitations.findByTokenHash(SecureTokens.sha256(rawToken))
                .filter(i -> i.isUsable(now))
                .orElseThrow(InvitationAcceptance::invalid);
    }

    private Tenant activeTenant(TeamInvitation invitation) {
        return tenants.findById(invitation.getTenantId()).filter(Tenant::isActive)
                .orElseThrow(InvitationAcceptance::invalid);
    }

    private static ApiException invalid() {
        return ApiException.unprocessable("INVALID_INVITATION",
                "Convite inválido ou expirado. Peça um novo convite à barbearia.");
    }
}
