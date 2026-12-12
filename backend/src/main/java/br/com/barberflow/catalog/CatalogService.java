package br.com.barberflow.catalog;

import br.com.barberflow.audit.AuditService;
import br.com.barberflow.barber.BarberService;
import br.com.barberflow.shared.error.ApiException;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Catálogo de serviços da barbearia atual e quais barbeiros executam cada um.
 * Todo ID recebido (serviço ou barbeiro) é conferido no tenant atual.
 */
@Service
public class CatalogService {

    /** Serviço com os barbeiros habilitados. */
    public record ServiceView(ServiceOffering service, Set<UUID> barberIds) {}

    private final ServiceOfferingRepository services;
    private final BarberServiceLinkRepository links;
    private final BarberService barbers;
    private final AuditService audit;

    public CatalogService(ServiceOfferingRepository services, BarberServiceLinkRepository links,
                          BarberService barbers, AuditService audit) {
        this.services = services;
        this.links = links;
        this.barbers = barbers;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public List<ServiceView> list() {
        Map<UUID, Set<UUID>> barbersByService = links.findAll().stream()
                .collect(Collectors.groupingBy(BarberServiceLink::getServiceId,
                        Collectors.mapping(BarberServiceLink::getBarberId, Collectors.toSet())));
        return services.findAllByOrderByNameAsc().stream()
                .map(s -> new ServiceView(s, barbersByService.getOrDefault(s.getId(), Set.of())))
                .toList();
    }

    @Transactional(readOnly = true)
    public ServiceView get(UUID id) {
        return view(require(id));
    }

    @Transactional
    public ServiceView create(ServiceDetails details, Collection<UUID> barberIds) {
        if (services.existsByNameIgnoreCase(details.name())) {
            throw nameTaken();
        }
        ServiceOffering service = services.save(new ServiceOffering(details));
        replaceBarbersOf(service.getId(), barberIds);
        audit.record("SERVICE_CREATED", "service", service.getId(), null);
        return view(service);
    }

    @Transactional
    public ServiceView update(UUID id, ServiceDetails details, Collection<UUID> barberIds) {
        ServiceOffering service = require(id);
        if (services.existsByNameIgnoreCaseAndIdNot(details.name(), id)) {
            throw nameTaken();
        }
        service.update(details);
        replaceBarbersOf(id, barberIds);
        audit.record("SERVICE_UPDATED", "service", id,
                Map.of("priceCents", details.priceCents(), "durationMinutes", details.durationMinutes()));
        return view(service);
    }

    @Transactional
    public ServiceView changeStatus(UUID id, ServiceStatus status) {
        ServiceOffering service = require(id);
        service.changeStatus(status);
        audit.record("SERVICE_STATUS_CHANGED", "service", id, Map.of("status", status.name()));
        return view(service);
    }

    /** Serviço ativo da barbearia atual; inexistente ou inativo → 422. */
    @Transactional(readOnly = true)
    public ServiceOffering requireActive(UUID id) {
        return services.findById(id).filter(ServiceOffering::isActive).orElseThrow(() ->
                ApiException.unprocessable("INVALID_SERVICE", "Serviço indisponível."));
    }

    /** Barbeiros habilitados para o serviço (sem filtrar status). */
    @Transactional(readOnly = true)
    public Set<UUID> barbersOf(UUID serviceId) {
        return links.findAllByServiceId(serviceId).stream().map(BarberServiceLink::getBarberId)
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    /** Serviços que o barbeiro executa. */
    @Transactional(readOnly = true)
    public Set<UUID> servicesOf(UUID barberId) {
        barbers.require(barberId);
        return links.findAllByBarberId(barberId).stream().map(BarberServiceLink::getServiceId)
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    /** Define, a partir do barbeiro, a lista completa de serviços que ele executa. */
    @Transactional
    public Set<UUID> replaceServicesOf(UUID barberId, Collection<UUID> serviceIds) {
        barbers.require(barberId);
        Set<UUID> wanted = new LinkedHashSet<>(serviceIds);
        if (services.findAllByIdIn(wanted).size() != wanted.size()) {
            throw ApiException.unprocessable("INVALID_SERVICE", "Um ou mais serviços informados não foram encontrados.");
        }
        sync(links.findAllByBarberId(barberId), BarberServiceLink::getServiceId, wanted,
                serviceId -> new BarberServiceLink(barberId, serviceId));
        audit.record("BARBER_SERVICES_UPDATED", "barber", barberId, Map.of("services", wanted.size()));
        return wanted;
    }

    private void replaceBarbersOf(UUID serviceId, Collection<UUID> barberIds) {
        Set<UUID> wanted = new LinkedHashSet<>(barberIds);
        barbers.requireAll(wanted);
        sync(links.findAllByServiceId(serviceId), BarberServiceLink::getBarberId, wanted,
                barberId -> new BarberServiceLink(barberId, serviceId));
    }

    /** Remove os vínculos que saíram e cria os que entraram, preservando os demais. */
    private void sync(List<BarberServiceLink> current, Function<BarberServiceLink, UUID> key, Set<UUID> wanted,
                      Function<UUID, BarberServiceLink> factory) {
        Set<UUID> existing = current.stream().map(key).collect(Collectors.toSet());
        current.stream().filter(l -> !wanted.contains(key.apply(l))).forEach(links::delete);
        wanted.stream().filter(id -> !existing.contains(id)).map(factory).forEach(links::save);
    }

    private ServiceOffering require(UUID id) {
        return services.findById(id).orElseThrow(() -> ApiException.notFound("Serviço"));
    }

    private ServiceView view(ServiceOffering service) {
        Set<UUID> barberIds = links.findAllByServiceId(service.getId()).stream()
                .map(BarberServiceLink::getBarberId).collect(Collectors.toSet());
        return new ServiceView(service, barberIds);
    }

    private static ApiException nameTaken() {
        return ApiException.conflict("SERVICE_NAME_TAKEN", "Já existe um serviço com este nome.");
    }
}
