package br.com.barberflow.subscription;

import br.com.barberflow.shared.error.ApiException;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Plano e limites da barbearia atual. Os limites valem para novos cadastros: reduzir o
 * plano não remove barbeiros nem acessos que já existem, apenas impede novos.
 */
@Service
public class SubscriptionService {

    /** Assinatura atual com o plano. */
    public record Current(TenantSubscription subscription, SubscriptionPlan plan) {}

    private final TenantSubscriptionRepository subscriptions;
    private final SubscriptionPlanRepository plans;

    public SubscriptionService(TenantSubscriptionRepository subscriptions, SubscriptionPlanRepository plans) {
        this.subscriptions = subscriptions;
        this.plans = plans;
    }

    @Transactional(readOnly = true)
    public Optional<Current> current() {
        return subscriptions.findFirstBy()
                .flatMap(s -> plans.findById(s.getPlanId()).map(p -> new Current(s, p)));
    }

    /** @param activeBarbers barbeiros ativos hoje (antes do novo). */
    @Transactional(readOnly = true)
    public void requireBarberSlot(long activeBarbers) {
        current().map(Current::plan).map(SubscriptionPlan::getMaxBarbers)
                .filter(max -> activeBarbers >= max)
                .ifPresent(max -> {
                    throw limitReached("O plano da barbearia permite até " + max + " barbeiro"
                            + (max == 1 ? "" : "s") + " ativo" + (max == 1 ? "" : "s") + ".");
                });
    }

    /** @param staffUsers acessos ativos (inclui o proprietário) mais convites pendentes. */
    @Transactional(readOnly = true)
    public void requireStaffSlot(long staffUsers) {
        current().map(Current::plan).map(SubscriptionPlan::getMaxStaffUsers)
                .filter(max -> staffUsers >= max)
                .ifPresent(max -> {
                    throw limitReached("O plano da barbearia permite até " + max + " acesso"
                            + (max == 1 ? "" : "s") + " da equipe, contando o proprietário e os convites pendentes.");
                });
    }

    /** O plano inclui mensagens automáticas pelo WhatsApp? Sem assinatura, mantém o comportamento anterior. */
    @Transactional(readOnly = true)
    public boolean whatsappAllowed() {
        return current().map(c -> c.plan().isWhatsappEnabled()).orElse(true);
    }

    private static ApiException limitReached(String message) {
        return ApiException.unprocessable("PLAN_LIMIT_REACHED",
                message + " Fale com o suporte do BarberFlow para mudar de plano.");
    }
}
