package br.com.barberflow.platform;

import br.com.barberflow.barber.BarberRepository;
import br.com.barberflow.barber.BarberStatus;
import br.com.barberflow.subscription.SubscriptionService;
import br.com.barberflow.subscription.SubscriptionService.Current;
import br.com.barberflow.team.TeamInvitationRepository;
import br.com.barberflow.user.MembershipStatus;
import br.com.barberflow.user.TenantUserRepository;
import java.time.Clock;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Plano da barbearia atual com o uso de cada limite (mesma contagem usada para bloquear novos cadastros). */
@Service
public class PlanUsageService {

    public record PlanUsage(Optional<Current> current, long activeBarbers, long staffUsers) {}

    private final SubscriptionService subscriptions;
    private final BarberRepository barbers;
    private final TenantUserRepository memberships;
    private final TeamInvitationRepository invitations;
    private final Clock clock;

    public PlanUsageService(SubscriptionService subscriptions, BarberRepository barbers,
                            TenantUserRepository memberships, TeamInvitationRepository invitations, Clock clock) {
        this.subscriptions = subscriptions;
        this.barbers = barbers;
        this.memberships = memberships;
        this.invitations = invitations;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public PlanUsage current() {
        return new PlanUsage(subscriptions.current(), barbers.countByStatus(BarberStatus.ACTIVE),
                memberships.countByStatus(MembershipStatus.ACTIVE)
                        + invitations.countByAcceptedAtIsNullAndExpiresAtAfter(clock.instant()));
    }
}
