package br.com.barberflow.barber;

import br.com.barberflow.audit.AuditService;
import br.com.barberflow.media.MediaFile;
import br.com.barberflow.media.MediaService;
import br.com.barberflow.media.MediaService.ImageUse;
import br.com.barberflow.shared.error.ApiException;
import br.com.barberflow.subscription.SubscriptionService;
import br.com.barberflow.user.TenantUser;
import br.com.barberflow.user.TenantUserRepository;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

/** Cadastro de barbeiros da barbearia atual. IDs de outra barbearia resultam em 404. */
@Service
public class BarberService {

    /** Barbeiro com o usuário da equipe vinculado (se houver). */
    public record BarberView(Barber barber, TenantUser member) {}

    private final BarberRepository barbers;
    private final TenantUserRepository memberships;
    private final MediaService media;
    private final AuditService audit;
    private final ApplicationEventPublisher events;
    private final SubscriptionService subscriptions;

    public BarberService(BarberRepository barbers, TenantUserRepository memberships, MediaService media,
                         AuditService audit, ApplicationEventPublisher events,
                         SubscriptionService subscriptions) {
        this.subscriptions = subscriptions;
        this.barbers = barbers;
        this.memberships = memberships;
        this.media = media;
        this.audit = audit;
        this.events = events;
    }

    @Transactional(readOnly = true)
    public List<BarberView> list() {
        Map<UUID, TenantUser> members = memberships.findAllWithUser().stream()
                .collect(Collectors.toMap(TenantUser::getId, Function.identity()));
        return barbers.findAllByOrderByNameAsc().stream()
                .map(b -> new BarberView(b, b.getMemberId() == null ? null : members.get(b.getMemberId())))
                .toList();
    }

    @Transactional(readOnly = true)
    public BarberView get(UUID id) {
        return view(require(id));
    }

    /** Barbeiro do tenant atual; de outra barbearia ou inexistente → 404. */
    @Transactional(readOnly = true)
    public Barber require(UUID id) {
        return barbers.findById(id).orElseThrow(() -> ApiException.notFound("Barbeiro"));
    }

    /** Barbeiros do tenant atual com os IDs informados; qualquer ID desconhecido → 422. */
    @Transactional(readOnly = true)
    public List<Barber> requireAll(Collection<UUID> ids) {
        List<Barber> found = barbers.findAllByIdIn(ids);
        if (found.size() != ids.stream().distinct().count()) {
            throw ApiException.unprocessable("INVALID_BARBER", "Um ou mais barbeiros informados não foram encontrados.");
        }
        return found;
    }

    /** Barbeiro vinculado ao usuário da equipe (perfil BARBER vê a própria agenda). */
    @Transactional(readOnly = true)
    public Optional<Barber> findByMember(UUID membershipId) {
        return membershipId == null ? Optional.empty() : barbers.findByMemberId(membershipId);
    }

    /**
     * Bloqueia os barbeiros até o fim da transação, serializando reservas
     * concorrentes para o mesmo profissional (a verificação de conflito que vem
     * depois enxerga tudo o que foi confirmado antes).
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public List<Barber> lockForBooking(Collection<UUID> ids) {
        return ids.isEmpty() ? List.of() : barbers.lockAllByIdIn(ids);
    }

    @Transactional
    public BarberView create(BarberProfile profile, UUID memberId) {
        validateMember(memberId, null);
        subscriptions.requireBarberSlot(barbers.countByStatus(BarberStatus.ACTIVE));
        Barber barber = barbers.save(new Barber(profile, memberId));
        events.publishEvent(new BarberCreatedEvent(barber.getId()));
        audit.record("BARBER_CREATED", "barber", barber.getId(), null);
        return view(barber);
    }

    @Transactional
    public BarberView update(UUID id, BarberProfile profile, UUID memberId) {
        Barber barber = require(id);
        validateMember(memberId, id);
        barber.update(profile, memberId);
        audit.record("BARBER_UPDATED", "barber", id, null);
        return view(barber);
    }

    @Transactional
    public BarberView changeStatus(UUID id, BarberStatus status) {
        Barber barber = require(id);
        if (status == BarberStatus.ACTIVE && !barber.isActive()) {
            subscriptions.requireBarberSlot(barbers.countByStatus(BarberStatus.ACTIVE));
        }
        barber.changeStatus(status);
        audit.record("BARBER_STATUS_CHANGED", "barber", id, Map.of("status", status.name()));
        return view(barber);
    }

    @Transactional
    public BarberView replacePhoto(UUID id, MultipartFile upload) {
        Barber barber = require(id);
        MediaFile stored = media.store(upload, ImageUse.PHOTO);
        media.delete(barber.replacePhoto(stored.getId()));
        audit.record("BARBER_PHOTO_UPDATED", "barber", id, null);
        return view(barber);
    }

    @Transactional
    public BarberView removePhoto(UUID id) {
        Barber barber = require(id);
        media.delete(barber.replacePhoto(null));
        audit.record("BARBER_PHOTO_REMOVED", "barber", id, null);
        return view(barber);
    }

    /**
     * Vincula o barbeiro a um usuário recém-criado pelo aceite de um convite.
     * Executa na transação do chamador (contexto de sistema), por isso confere o
     * tenant explicitamente. Se o barbeiro já tiver outro vínculo, nada muda.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void linkMemberIfFree(UUID tenantId, UUID barberId, UUID membershipId) {
        barbers.findById(barberId)
                .filter(b -> b.getTenantId().equals(tenantId))
                .filter(b -> b.getMemberId() == null)
                .ifPresent(b -> b.linkMember(membershipId));
    }

    private void validateMember(UUID memberId, UUID barberId) {
        if (memberId == null) {
            return;
        }
        if (memberships.findById(memberId).isEmpty()) {
            throw ApiException.unprocessable("INVALID_MEMBER", "Usuário da equipe não encontrado.");
        }
        boolean taken = barberId == null ? barbers.existsByMemberId(memberId)
                : barbers.existsByMemberIdAndIdNot(memberId, barberId);
        if (taken) {
            throw ApiException.conflict("MEMBER_ALREADY_LINKED", "Este usuário já está vinculado a outro barbeiro.");
        }
    }

    private BarberView view(Barber barber) {
        TenantUser member = Optional.ofNullable(barber.getMemberId())
                .flatMap(memberships::findWithUserById).orElse(null);
        return new BarberView(barber, member);
    }
}
