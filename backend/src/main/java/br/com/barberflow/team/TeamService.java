package br.com.barberflow.team;

import br.com.barberflow.audit.AuditService;
import br.com.barberflow.barber.Barber;
import br.com.barberflow.barber.BarberService;
import br.com.barberflow.shared.error.ApiException;
import br.com.barberflow.shared.security.AuthenticatedUser;
import br.com.barberflow.shared.security.CurrentUser;
import br.com.barberflow.shared.security.SecureTokens;
import br.com.barberflow.shared.tenancy.TenantContext;
import br.com.barberflow.shared.tenancy.TenantTransactions;
import br.com.barberflow.subscription.SubscriptionService;
import br.com.barberflow.team.InvitationMailer.InvitationMail;
import br.com.barberflow.tenant.TenantService;
import br.com.barberflow.user.MembershipStatus;
import br.com.barberflow.user.TenantRole;
import br.com.barberflow.user.TenantUser;
import br.com.barberflow.user.TenantUserRepository;
import br.com.barberflow.user.UserRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Equipe da barbearia atual: membros (vínculos) e convites.
 *
 * <p>Regras: o proprietário não é alterado por aqui (sempre resta um OWNER ativo);
 * convites concedem apenas MANAGER ou BARBER; um e-mail que já tem conta no
 * BarblyDigital não pode ser convidado enquanto o vínculo de uma conta a várias
 * barbearias não estiver disponível.
 */
@Service
public class TeamService {

    /** Comando de convite, já normalizado. */
    public record InviteCommand(String email, String fullName, TenantRole role, UUID barberId) {}

    private final TenantTransactions tx;
    private final TenantUserRepository memberships;
    private final TeamInvitationRepository invitations;
    private final UserRepository users;
    private final BarberService barbers;
    private final TenantService tenants;
    private final InvitationMailer mailer;
    private final AuditService audit;
    private final TeamProperties props;
    private final Clock clock;
    private final SubscriptionService subscriptions;

    public TeamService(TenantTransactions tx, TenantUserRepository memberships, TeamInvitationRepository invitations,
                       UserRepository users, BarberService barbers, TenantService tenants, InvitationMailer mailer,
                       AuditService audit, TeamProperties props, Clock clock,
                       SubscriptionService subscriptions) {
        this.subscriptions = subscriptions;
        this.tx = tx;
        this.memberships = memberships;
        this.invitations = invitations;
        this.users = users;
        this.barbers = barbers;
        this.tenants = tenants;
        this.mailer = mailer;
        this.audit = audit;
        this.props = props;
        this.clock = clock;
    }

    // ---------------------------------------------------------------- membros

    @Transactional(readOnly = true)
    public List<TenantUser> list() {
        return memberships.findAllWithUser();
    }

    /** Membros de outra barbearia resultam em 404 (o filtro de tenant os torna invisíveis). */
    @Transactional(readOnly = true)
    public TenantUser get(UUID id) {
        return memberships.findWithUserById(id).orElseThrow(() -> ApiException.notFound("Membro da equipe"));
    }

    @Transactional
    public TenantUser updateMember(UUID id, TenantRole role, MembershipStatus status) {
        TenantUser member = get(id);
        if (member.getRole() == TenantRole.OWNER) {
            throw ApiException.unprocessable("OWNER_IMMUTABLE", "O proprietário não pode ser alterado.");
        }
        requireAssignable(role);
        if (status == MembershipStatus.ACTIVE && !member.isActive()) {
            requireStaffSlot(clock.instant());
        }
        member.changeRole(role);
        member.changeStatus(status);
        audit.record("TEAM_MEMBER_UPDATED", "tenant_user", id, Map.of("role", role.name(), "status", status.name()));
        return member;
    }

    /** Acessos ativos (inclui o proprietário) + convites pendentes contam para o limite do plano. */
    private void requireStaffSlot(Instant now) {
        subscriptions.requireStaffSlot(memberships.countByStatus(MembershipStatus.ACTIVE)
                + invitations.countByAcceptedAtIsNullAndExpiresAtAfter(now));
    }

    // ---------------------------------------------------------------- convites

    @Transactional(readOnly = true)
    public List<TeamInvitation> invitations() {
        return invitations.findAllByAcceptedAtIsNullOrderByCreatedAtAsc();
    }

    /** Cria o convite e envia o e-mail depois de confirmar a transação. */
    public TeamInvitation invite(InviteCommand cmd) {
        requireAssignable(cmd.role());
        AuthenticatedUser inviter = CurrentUser.require();
        record Created(TeamInvitation invitation, InvitationMail mail) {}
        Created created = tx.inTenant(TenantContext.requireTenantId(), () -> {
            if (users.existsByEmail(cmd.email())) {
                throw ApiException.conflict("EMAIL_TAKEN",
                        "Este e-mail já tem uma conta no BarblyDigital. Use outro e-mail para o convite.");
            }
            Instant now = clock.instant();
            invitations.findByEmailAndAcceptedAtIsNull(cmd.email()).ifPresent(existing -> {
                if (!existing.isExpired(now)) {
                    throw ApiException.conflict("INVITATION_PENDING",
                            "Já existe um convite pendente para este e-mail. Use a opção de reenviar.");
                }
                invitations.delete(existing);
                invitations.flush();
            });
            requireStaffSlot(now);
            if (cmd.barberId() != null) {
                Barber barber = barbers.require(cmd.barberId());
                if (barber.getMemberId() != null) {
                    throw ApiException.conflict("MEMBER_ALREADY_LINKED", "Este barbeiro já tem acesso ao sistema.");
                }
            }
            String rawToken = SecureTokens.newToken();
            TeamInvitation invitation = invitations.save(new TeamInvitation(cmd.email(), cmd.fullName(), cmd.role(),
                    cmd.barberId(), SecureTokens.sha256(rawToken), now.plus(props.invitationTtl()), inviter.userId()));
            audit.record("TEAM_INVITATION_CREATED", "team_invitation", invitation.getId(),
                    Map.of("role", cmd.role().name()));
            return new Created(invitation, mail(invitation, inviter, rawToken));
        });
        mailer.send(created.mail());
        return created.invitation();
    }

    /** Gera um novo link (o anterior deixa de valer), renova a validade e reenvia o e-mail. */
    public TeamInvitation resend(UUID invitationId) {
        AuthenticatedUser inviter = CurrentUser.require();
        record Renewed(TeamInvitation invitation, InvitationMail mail) {}
        Renewed renewed = tx.inTenant(TenantContext.requireTenantId(), () -> {
            TeamInvitation invitation = requirePending(invitationId);
            String rawToken = SecureTokens.newToken();
            invitation.renew(SecureTokens.sha256(rawToken), clock.instant().plus(props.invitationTtl()));
            audit.record("TEAM_INVITATION_RESENT", "team_invitation", invitationId, null);
            return new Renewed(invitation, mail(invitation, inviter, rawToken));
        });
        mailer.send(renewed.mail());
        return renewed.invitation();
    }

    @Transactional
    public void cancel(UUID invitationId) {
        invitations.delete(requirePending(invitationId));
        audit.record("TEAM_INVITATION_CANCELLED", "team_invitation", invitationId, null);
    }

    private TeamInvitation requirePending(UUID id) {
        return invitations.findByIdAndAcceptedAtIsNull(id).orElseThrow(() -> ApiException.notFound("Convite"));
    }

    private InvitationMail mail(TeamInvitation invitation, AuthenticatedUser inviter, String rawToken) {
        return new InvitationMail(invitation.getEmail(), invitation.getFullName(), tenants.current().getTradeName(),
                inviter.fullName(), invitation.getRole(), rawToken);
    }

    private static void requireAssignable(TenantRole role) {
        if (role != TenantRole.MANAGER && role != TenantRole.BARBER) {
            throw ApiException.unprocessable("INVALID_ROLE", "Perfil inválido. Escolha gerente ou barbeiro.");
        }
    }

    /** Retenção (contexto de sistema): convites vencidos (o e-mail do convidado sai do banco). */
    @Transactional(propagation = Propagation.MANDATORY)
    public int purgeInvitationsBefore(Instant cutoff) {
        return invitations.deleteExpiredBefore(cutoff);
    }
}
