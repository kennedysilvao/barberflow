package br.com.barberflow.appointment;

import br.com.barberflow.appointment.AvailabilityService.Slot;
import br.com.barberflow.barber.Barber;
import br.com.barberflow.barber.BarberService;
import br.com.barberflow.catalog.CatalogService;
import br.com.barberflow.catalog.ServiceOffering;
import br.com.barberflow.customer.Customer;
import br.com.barberflow.customer.CustomerService;
import br.com.barberflow.schedule.Interval;
import br.com.barberflow.shared.error.ApiException;
import br.com.barberflow.shared.security.AuthenticatedUser;
import br.com.barberflow.shared.security.CurrentUser;
import br.com.barberflow.shared.security.SecureTokens;
import br.com.barberflow.tenant.TenantService;
import br.com.barberflow.tenant.TenantSettings;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Agendamentos da barbearia atual: consulta, marcação (painel e página pública),
 * remarcação, mudança de status e cancelamento.
 *
 * <p><b>Concorrência.</b> Antes de verificar a disponibilidade, a marcação trava as
 * linhas dos barbeiros candidatos ({@code SELECT ... FOR UPDATE}, em ordem de ID).
 * Duas reservas simultâneas para o mesmo barbeiro são serializadas e a segunda
 * enxerga a primeira. A exclusion constraint {@code appointments_no_overlap} é a
 * garantia final no banco; sua violação vira 409 {@code SLOT_UNAVAILABLE}.
 */
@Service
public class AppointmentService {

    /** Pedido de marcação. {@code barberId} nulo = qualquer profissional disponível. */
    public record BookingRequest(UUID serviceId, UUID barberId, LocalDate date, LocalTime time, String notes,
                                 UUID idempotencyKey) {}

    /** Remarcação/edição feita pela equipe. */
    public record ChangeRequest(UUID serviceId, UUID barberId, LocalDate date, LocalTime time, String notes) {}

    /** Agendamento com os dados de exibição, horários no fuso da barbearia. */
    public record AppointmentView(Appointment appointment, Customer customer, Barber barber, ZoneId zone) {}

    public record AppointmentDetail(AppointmentView view, List<AppointmentHistory> history) {}

    /** Resultado da marcação online: o token de gestão só existe aqui (no banco, apenas o hash). */
    public record OnlineBooking(AppointmentView view, String manageToken) {}

    /** Visão do cliente pelo link de gestão. */
    public record CustomerAppointment(AppointmentView view, Instant cancellationDeadline, boolean canCancel) {}

    /** Quem a requisição pode ver: tudo, apenas um barbeiro, ou nada. */
    private record Scope(boolean all, UUID barberId) {
        static final Scope NONE = new Scope(false, null);

        boolean sees(UUID barber) {
            return all || (barberId != null && barberId.equals(barber));
        }
    }

    /** Regras de tempo aplicadas a cada origem. */
    private record Rules(Instant earliest, LocalDate lastDate, int step, boolean alignToStep) {}

    private static final int STAFF_MAX_DAYS_AHEAD = 365;
    private static final int MAX_RANGE_DAYS = 42;
    private static final int MAX_OPEN_ONLINE_BOOKINGS = 3;

    private final AppointmentRepository appointments;
    private final AppointmentHistoryRepository history;
    private final AvailabilityService availability;
    private final CatalogService catalog;
    private final BarberService barbers;
    private final CustomerService customers;
    private final TenantService tenants;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    public AppointmentService(AppointmentRepository appointments, AppointmentHistoryRepository history,
                              AvailabilityService availability, CatalogService catalog, BarberService barbers,
                              CustomerService customers, TenantService tenants, ApplicationEventPublisher events,
                              Clock clock) {
        this.appointments = appointments;
        this.history = history;
        this.availability = availability;
        this.catalog = catalog;
        this.barbers = barbers;
        this.customers = customers;
        this.tenants = tenants;
        this.events = events;
        this.clock = clock;
    }

    // ================================================================ consulta (painel)

    /**
     * Agendamentos que começam entre as datas (inclusive), no fuso da barbearia.
     * Quem não gerencia a agenda vê apenas os agendamentos do próprio barbeiro.
     */
    @Transactional(readOnly = true)
    public List<AppointmentView> list(LocalDate from, LocalDate to, UUID barberFilter) {
        if (to.isBefore(from) || from.plusDays(MAX_RANGE_DAYS).isBefore(to)) {
            throw ApiException.unprocessable("INVALID_RANGE", "Consulte períodos de até 6 semanas.");
        }
        Scope scope = scope();
        UUID barberId = barberFilter;
        if (!scope.all()) {
            if (scope.barberId() == null || (barberFilter != null && !barberFilter.equals(scope.barberId()))) {
                return List.of();
            }
            barberId = scope.barberId();
        }
        ZoneId zone = tenants.zone();
        Instant start = from.atStartOfDay(zone).toInstant();
        Instant end = to.plusDays(1).atStartOfDay(zone).toInstant();
        List<Appointment> found = barberId == null
                ? appointments.findAllByStartsAtGreaterThanEqualAndStartsAtLessThanOrderByStartsAtAsc(start, end)
                : appointments.findAllByBarberIdAndStartsAtGreaterThanEqualAndStartsAtLessThanOrderByStartsAtAsc(
                        barberId, start, end);
        return views(found, zone);
    }

    @Transactional(readOnly = true)
    public AppointmentDetail detail(UUID id) {
        Appointment appointment = requireVisible(id);
        return new AppointmentDetail(view(appointment, tenants.zone()),
                history.findAllByAppointmentIdOrderByCreatedAtAsc(id));
    }

    /** Histórico do cliente (mais recentes primeiro). */
    @Transactional(readOnly = true)
    public List<AppointmentView> customerHistory(UUID customerId) {
        customers.require(customerId);
        return views(appointments.findTop200ByCustomerIdOrderByStartsAtDesc(customerId), tenants.zone());
    }

    // ================================================================ disponibilidade

    /** Horários livres para a equipe (sem antecedência mínima; até 1 ano). */
    @Transactional(readOnly = true)
    public List<Slot> staffAvailability(UUID serviceId, UUID barberId, LocalDate date, UUID ignoredAppointmentId) {
        ServiceOffering service = catalog.requireActive(serviceId);
        int duration = service.getDurationMinutes();
        if (ignoredAppointmentId != null) {
            Appointment current = requireVisible(ignoredAppointmentId);
            if (current.getServiceId().equals(serviceId)) {
                duration = current.getDurationMinutes(); // mantém a duração registrada
            }
        }
        return slots(service, duration, barberId, date, rules(AppointmentSource.STAFF), ignoredAppointmentId);
    }

    /** Horários livres para a página pública (antecedência mínima e limite de dias da barbearia). */
    @Transactional(readOnly = true)
    public List<Slot> onlineAvailability(UUID serviceId, UUID barberId, LocalDate date) {
        ServiceOffering service = catalog.requireActive(serviceId);
        return slots(service, service.getDurationMinutes(), barberId, date, rules(AppointmentSource.ONLINE), null);
    }

    private List<Slot> slots(ServiceOffering service, int duration, UUID barberId, LocalDate date, Rules rules,
                             UUID ignoredAppointmentId) {
        ZoneId zone = tenants.zone();
        if (date.isBefore(LocalDate.ofInstant(clock.instant(), zone)) || date.isAfter(rules.lastDate())) {
            return List.of();
        }
        List<Barber> candidates = candidates(service, barberId, false);
        Map<UUID, List<Interval>> free = availability.freeWindows(ids(candidates), date, zone, ignoredAppointmentId);
        return AvailabilityService.slots(free, date, zone, duration, rules.step(), rules.earliest());
    }

    // ================================================================ marcação

    /** Marcação feita pela equipe para um cliente cadastrado. Sempre confirmada. */
    @Transactional
    public AppointmentView bookByStaff(UUID customerId, BookingRequest request) {
        Customer customer = customers.require(customerId);
        if (customer.isAnonymized()) {
            throw ApiException.unprocessable("CUSTOMER_ANONYMIZED",
                    "Os dados deste cliente foram excluídos. Cadastre-o novamente para agendar.");
        }
        Appointment appointment = book(customer, request, AppointmentSource.STAFF, null);
        return view(appointment, tenants.zone());
    }

    /**
     * Marcação da página pública. Fica pendente se a barbearia aprova manualmente.
     * Executa na transação do chamador (contexto do tenant resolvido pelo slug).
     *
     * @param contactEmail e-mail informado pelo cliente; as notificações deste agendamento vão para ele
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public OnlineBooking bookOnline(Customer customer, BookingRequest request, String contactEmail) {
        long open = appointments.countByCustomerIdAndSourceAndStatusInAndStartsAtAfter(customer.getId(),
                AppointmentSource.ONLINE, AppointmentStatus.OPEN, clock.instant());
        if (open >= MAX_OPEN_ONLINE_BOOKINGS && existingFor(request.idempotencyKey(), customer) == null) {
            throw ApiException.unprocessable("TOO_MANY_BOOKINGS",
                    "Você já tem horários marcados. Para marcar outro, fale com a barbearia.");
        }
        Appointment appointment = book(customer, request, AppointmentSource.ONLINE, contactEmail);
        String token = SecureTokens.newToken();
        appointment.assignManageToken(SecureTokens.sha256(token));
        return new OnlineBooking(view(appointment, tenants.zone()), token);
    }

    private Appointment book(Customer customer, BookingRequest request, AppointmentSource source,
                             String contactEmail) {
        Appointment existing = existingFor(request.idempotencyKey(), customer);
        if (existing != null) {
            return existing; // repetição do mesmo pedido (duplo clique, nova tentativa da rede)
        }
        TenantSettings settings = tenants.settings().settings();
        ZoneId zone = tenants.zone();
        ServiceOffering service = catalog.requireActive(request.serviceId());
        Instant start = validateStart(request.date(), request.time(), rules(source), zone);

        List<Barber> candidates = candidates(service, request.barberId(), true);
        Interval wanted = new Interval(start, start.plus(Duration.ofMinutes(service.getDurationMinutes())));
        Barber barber = chooseBarber(candidates, wanted, request.date(), zone, null);
        ensureCustomerFree(customer.getId(), wanted, null);

        AppointmentStatus status = source == AppointmentSource.ONLINE && !settings.isAutoConfirmAppointments()
                ? AppointmentStatus.PENDING : AppointmentStatus.CONFIRMED;
        Appointment appointment = new Appointment(customer.getId(), barber.getId(), service, start, status, source,
                request.notes(), source == AppointmentSource.STAFF ? currentUserId() : null, request.idempotencyKey());
        // Antes do evento de criação: a notificação de confirmação depende do e-mail.
        appointment.useContactEmail(contactEmail);
        saveChecked(appointment);
        record(appointment, HistoryEvent.CREATED, null, null, null,
                source == AppointmentSource.ONLINE ? Actor.CUSTOMER : Actor.STAFF, null);
        return appointment;
    }

    private Appointment existingFor(UUID idempotencyKey, Customer customer) {
        if (idempotencyKey == null) {
            return null;
        }
        return appointments.findByIdempotencyKey(idempotencyKey).map(found -> {
            if (!found.getCustomerId().equals(customer.getId())) {
                throw ApiException.conflict("DUPLICATE_REQUEST", "Pedido repetido. Recarregue a página e tente novamente.");
            }
            return found;
        }).orElse(null);
    }

    // ================================================================ remarcação e edição

    /** Remarca (data, horário, barbeiro) e/ou troca o serviço; observações podem mudar sempre. */
    @Transactional
    public AppointmentView change(UUID id, ChangeRequest request) {
        Appointment appointment = requireVisible(id);
        ZoneId zone = tenants.zone();
        boolean serviceChanged = !appointment.getServiceId().equals(request.serviceId());
        Instant requestedStart = request.date().atTime(request.time()).atZone(zone).toInstant();
        boolean moved = !appointment.getStartsAt().equals(requestedStart)
                || !appointment.getBarberId().equals(request.barberId());
        boolean notesChanged = !Objects.equals(appointment.getNotes(), request.notes());

        if (serviceChanged || moved) {
            if (!appointment.getStatus().isOpen()) {
                throw ApiException.unprocessable("APPOINTMENT_CLOSED",
                        "Somente agendamentos pendentes ou confirmados podem ser remarcados.");
            }
            ServiceOffering service = serviceChanged ? catalog.requireActive(request.serviceId()) : null;
            int duration = serviceChanged ? service.getDurationMinutes() : appointment.getDurationMinutes();
            UUID serviceId = serviceChanged ? service.getId() : appointment.getServiceId();
            Instant start = validateStart(request.date(), request.time(), rules(AppointmentSource.STAFF), zone);
            List<Barber> candidates = candidatesFor(serviceId, request.barberId(), true);
            Interval wanted = new Interval(start, start.plus(Duration.ofMinutes(duration)));
            Barber barber = chooseBarber(candidates, wanted, request.date(), zone, appointment.getId());
            ensureCustomerFree(appointment.getCustomerId(), wanted, appointment.getId());

            Instant previousStart = appointment.getStartsAt();
            UUID previousBarber = appointment.getBarberId();
            if (serviceChanged) {
                appointment.useService(service);
            }
            appointment.moveTo(barber.getId(), start);
            appointment.changeNotes(request.notes());
            saveChecked(appointment);
            if (moved) {
                record(appointment, HistoryEvent.RESCHEDULED, appointment.getStatus(), previousStart, previousBarber,
                        Actor.STAFF, null);
            } else {
                record(appointment, HistoryEvent.UPDATED, appointment.getStatus(), null, null, Actor.STAFF, null);
            }
        } else if (notesChanged) {
            appointment.changeNotes(request.notes());
            record(appointment, HistoryEvent.UPDATED, appointment.getStatus(), null, null, Actor.STAFF, null);
        }
        return view(appointment, zone);
    }

    // ================================================================ status

    /**
     * Muda o status. Quem gerencia a agenda pode tudo que a transição permite; o
     * barbeiro só registra "concluído" ou "não compareceu" nos próprios atendimentos.
     */
    @Transactional
    public AppointmentView changeStatus(UUID id, AppointmentStatus target, String reason) {
        Appointment appointment = requireVisible(id);
        boolean attendanceOnly = target == AppointmentStatus.COMPLETED || target == AppointmentStatus.NO_SHOW;
        if (!scope().all() && !attendanceOnly) {
            throw ApiException.forbidden("FORBIDDEN", "Você não tem permissão para esta operação.");
        }
        AppointmentStatus from = appointment.getStatus();
        if (!from.canMoveTo(target)) {
            throw ApiException.unprocessable("INVALID_STATUS_TRANSITION", "Não é possível mudar o agendamento para este status.");
        }
        Instant now = clock.instant();
        if (attendanceOnly && now.isBefore(appointment.getStartsAt())) {
            throw ApiException.unprocessable("APPOINTMENT_NOT_STARTED", "O atendimento ainda não começou.");
        }
        if (target == AppointmentStatus.CANCELLED) {
            appointment.cancel(Actor.STAFF, reason, now);
        } else {
            appointment.changeStatus(target);
        }
        record(appointment, HistoryEvent.STATUS_CHANGED, from, null, null, Actor.STAFF, reason);
        return view(appointment, tenants.zone());
    }

    // ================================================================ cliente (link de gestão)

    @Transactional(readOnly = true)
    public CustomerAppointment forCustomer(UUID id) {
        Appointment appointment = appointments.findById(id).orElseThrow(() -> ApiException.notFound("Agendamento"));
        Instant deadline = cancellationDeadline(appointment);
        boolean canCancel = appointment.getStatus().isOpen() && clock.instant().isBefore(deadline);
        return new CustomerAppointment(view(appointment, tenants.zone()), deadline, canCancel);
    }

    /** Cancelamento pelo cliente, respeitando a antecedência mínima configurada. */
    @Transactional
    public CustomerAppointment cancelByCustomer(UUID id, String reason) {
        Appointment appointment = appointments.findById(id).orElseThrow(() -> ApiException.notFound("Agendamento"));
        if (!appointment.getStatus().isOpen()) {
            throw ApiException.unprocessable("APPOINTMENT_CLOSED", "Este agendamento não pode mais ser cancelado.");
        }
        Instant now = clock.instant();
        if (!now.isBefore(cancellationDeadline(appointment))) {
            int hours = tenants.settings().settings().getCancellationMinHours();
            throw ApiException.unprocessable("CANCELLATION_WINDOW_CLOSED",
                    "O cancelamento online é permitido até " + hours + " h antes do horário. Fale com a barbearia.");
        }
        AppointmentStatus from = appointment.getStatus();
        appointment.cancel(Actor.CUSTOMER, reason, now);
        record(appointment, HistoryEvent.STATUS_CHANGED, from, null, null, Actor.CUSTOMER, reason);
        return new CustomerAppointment(view(appointment, tenants.zone()), cancellationDeadline(appointment), false);
    }

    private Instant cancellationDeadline(Appointment appointment) {
        int hours = tenants.settings().settings().getCancellationMinHours();
        return appointment.getStartsAt().minus(Duration.ofHours(hours));
    }

    // ================================================================ uso interno (outros módulos)

    /**
     * Agendamento com dados de exibição, SEM verificação de escopo do usuário: para
     * processos internos (notificações) já no contexto do tenant. Não expor em controller.
     */
    @Transactional(readOnly = true)
    public java.util.Optional<AppointmentView> findInternal(UUID id) {
        return appointments.findById(id).map(a -> view(a, tenants.zone()));
    }

    /** Vários agendamentos com dados de exibição, sem verificação de escopo (uso interno). */
    @Transactional(readOnly = true)
    public List<AppointmentView> findAllInternal(java.util.Collection<UUID> ids) {
        return ids.isEmpty() ? List.of() : views(appointments.findAllById(ids), tenants.zone());
    }

    /** Confirmados que começam em [from, to). */
    @Transactional(readOnly = true)
    public List<Appointment> confirmedStartingBetween(Instant from, Instant to) {
        return appointments.findAllByStatusAndStartsAtGreaterThanEqualAndStartsAtLessThan(
                AppointmentStatus.CONFIRMED, from, to);
    }

    // ================================================================ indicadores

    /**
     * Todos os agendamentos da barbearia que começam em [from, to), sem filtro de barbeiro.
     * Quem chama controla o acesso (indicadores exigem {@code DASHBOARD_VIEW}).
     */
    @Transactional(readOnly = true)
    public List<AppointmentFact> factsBetween(Instant from, Instant to) {
        return appointments.findFacts(from, to);
    }

    /** Agendamentos ainda em aberto (pendentes ou confirmados) a partir do instante. */
    @Transactional(readOnly = true)
    public long countOpenFrom(Instant from) {
        return appointments.countByStatusInAndStartsAtGreaterThanEqual(AppointmentStatus.OPEN, from);
    }

    // ================================================================ LGPD

    /** O cliente tem agendamento pendente ou confirmado que ainda não terminou? */
    @Transactional(readOnly = true)
    public boolean hasOpenAppointments(UUID customerId) {
        return appointments.existsByCustomerIdAndStatusInAndEndsAtAfter(customerId, AppointmentStatus.OPEN,
                clock.instant());
    }

    /**
     * Exclusão de dados do cliente: apaga observações e motivos escritos pelo cliente
     * e invalida os links de gestão. Horários, serviços e valores ficam no histórico.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void eraseCustomerData(UUID customerId) {
        List<Appointment> list = appointments.findAllByCustomerId(customerId);
        list.forEach(Appointment::eraseCustomerData);
        if (!list.isEmpty()) {
            history.findAllByAppointmentIdIn(list.stream().map(Appointment::getId).toList())
                    .forEach(AppointmentHistory::eraseCustomerReason);
        }
    }

    // ================================================================ regras internas

    private Rules rules(AppointmentSource source) {
        ZoneId zone = tenants.zone();
        TenantSettings settings = tenants.settings().settings();
        Instant now = clock.instant();
        LocalDate today = LocalDate.ofInstant(now, zone);
        if (source == AppointmentSource.ONLINE) {
            return new Rules(now.plus(Duration.ofMinutes(settings.getMinAdvanceMinutes())),
                    today.plusDays(settings.getMaxDaysAhead()), settings.getSlotIntervalMinutes(), true);
        }
        return new Rules(now, today.plusDays(STAFF_MAX_DAYS_AHEAD), settings.getSlotIntervalMinutes(), false);
    }

    private static Instant validateStart(LocalDate date, LocalTime time, Rules rules, ZoneId zone) {
        int minuteOfDay = time.getHour() * 60 + time.getMinute();
        if (time.getSecond() != 0 || time.getNano() != 0 || minuteOfDay % 5 != 0
                || (rules.alignToStep() && minuteOfDay % rules.step() != 0)) {
            throw ApiException.unprocessable("INVALID_TIME", "Horário inválido.");
        }
        Instant start = date.atTime(time).atZone(zone).toInstant();
        if (start.isBefore(rules.earliest())) {
            throw ApiException.unprocessable("TOO_SOON", "Este horário não está mais disponível para marcação.");
        }
        if (date.isAfter(rules.lastDate())) {
            throw ApiException.unprocessable("TOO_FAR", "A agenda ainda não está aberta para esta data.");
        }
        return start;
    }

    /** Barbeiros ativos habilitados para o serviço (ou o barbeiro pedido, se habilitado). */
    private List<Barber> candidates(ServiceOffering service, UUID requestedBarberId, boolean lock) {
        return candidatesFor(service.getId(), requestedBarberId, lock);
    }

    private List<Barber> candidatesFor(UUID serviceId, UUID requestedBarberId, boolean lock) {
        Set<UUID> enabled = catalog.barbersOf(serviceId);
        if (requestedBarberId != null && !enabled.contains(requestedBarberId)) {
            throw barberUnavailable();
        }
        Set<UUID> ids = requestedBarberId == null ? enabled : Set.of(requestedBarberId);
        List<Barber> found = lock ? barbers.lockForBooking(ids) : barbers.requireAll(ids);
        List<Barber> active = found.stream().filter(Barber::isActive).toList();
        if (requestedBarberId != null && active.isEmpty()) {
            throw barberUnavailable();
        }
        return active;
    }

    /**
     * Escolhe quem atende: o barbeiro pedido, se livre; em "qualquer profissional",
     * o que tem mais tempo livre no dia (distribui a agenda), depois por nome.
     */
    private Barber chooseBarber(List<Barber> candidates, Interval wanted, LocalDate date, ZoneId zone,
                                UUID ignoredAppointmentId) {
        Map<UUID, List<Interval>> free = availability.freeWindows(ids(candidates), date, zone, ignoredAppointmentId);
        return candidates.stream()
                .filter(b -> AvailabilityService.fits(free.get(b.getId()), wanted))
                .min(Comparator.comparing((Barber b) -> freeTime(free.get(b.getId()))).reversed()
                        .thenComparing(Barber::getName))
                .orElseThrow(AppointmentService::slotUnavailable);
    }

    private static Duration freeTime(List<Interval> windows) {
        return windows.stream().map(Interval::duration).reduce(Duration.ZERO, Duration::plus);
    }

    private void ensureCustomerFree(UUID customerId, Interval wanted, UUID ignoredAppointmentId) {
        boolean overlaps = appointments.findAllByCustomerIdAndStatusInAndStartsAtBeforeAndEndsAtAfter(
                        customerId, AppointmentStatus.OPEN, wanted.end(), wanted.start()).stream()
                .anyMatch(a -> !a.getId().equals(ignoredAppointmentId));
        if (overlaps) {
            throw ApiException.conflict("CUSTOMER_OVERLAP", "O cliente já tem um agendamento neste horário.");
        }
    }

    /** Grava e confere as restrições do banco imediatamente (conflito vira 409). */
    private void saveChecked(Appointment appointment) {
        try {
            appointments.saveAndFlush(appointment);
        } catch (DataIntegrityViolationException e) {
            if (mentions(e, "appointments_no_overlap")) {
                throw slotUnavailable();
            }
            if (mentions(e, "appointments_idempotency_uk")) {
                throw ApiException.conflict("DUPLICATE_REQUEST", "Pedido repetido. Recarregue a página e tente novamente.");
            }
            throw e;
        }
    }

    private static boolean mentions(Throwable error, String constraint) {
        for (Throwable t = error; t != null; t = t.getCause()) {
            if (t.getMessage() != null && t.getMessage().contains(constraint)) {
                return true;
            }
        }
        return false;
    }

    private void record(Appointment appointment, HistoryEvent event, AppointmentStatus from,
                        Instant previousStart, UUID previousBarber, Actor actor, String reason) {
        AppointmentHistory entry = history.save(new AppointmentHistory(appointment.getId(), event, from,
                appointment.getStatus(), previousStart, previousBarber, actor,
                actor == Actor.STAFF ? currentUserId() : null, reason));
        boolean barberChanged = previousBarber != null && !previousBarber.equals(appointment.getBarberId());
        events.publishEvent(new AppointmentEvent(appointment.getId(), entry.getId(), event, from,
                appointment.getStatus(), appointment.getCustomerId(), appointment.getStartsAt(), barberChanged));
    }

    private Appointment requireVisible(UUID id) {
        Appointment appointment = appointments.findById(id).orElseThrow(() -> ApiException.notFound("Agendamento"));
        if (!scope().sees(appointment.getBarberId())) {
            throw ApiException.notFound("Agendamento");
        }
        return appointment;
    }

    private Scope scope() {
        if (CurrentUser.hasAuthority("APPOINTMENTS_MANAGE")) {
            return new Scope(true, null);
        }
        return CurrentUser.find().map(AuthenticatedUser::membershipId)
                .flatMap(barbers::findByMember)
                .map(b -> new Scope(false, b.getId()))
                .orElse(Scope.NONE);
    }

    private static UUID currentUserId() {
        return CurrentUser.find().map(AuthenticatedUser::userId).orElse(null);
    }

    private List<AppointmentView> views(List<Appointment> list, ZoneId zone) {
        if (list.isEmpty()) {
            return List.of();
        }
        Map<UUID, Customer> customerMap = customers.byIds(list.stream().map(Appointment::getCustomerId).collect(Collectors.toSet()));
        Map<UUID, Barber> barberMap = barbers.requireAll(list.stream().map(Appointment::getBarberId).collect(Collectors.toSet()))
                .stream().collect(Collectors.toMap(Barber::getId, Function.identity()));
        return list.stream()
                .map(a -> new AppointmentView(a, customerMap.get(a.getCustomerId()), barberMap.get(a.getBarberId()), zone))
                .toList();
    }

    private AppointmentView view(Appointment appointment, ZoneId zone) {
        return views(List.of(appointment), zone).getFirst();
    }

    private static Set<UUID> ids(List<Barber> list) {
        return list.stream().map(Barber::getId).collect(Collectors.toSet());
    }

    private static ApiException slotUnavailable() {
        return ApiException.conflict("SLOT_UNAVAILABLE", "Este horário não está mais disponível. Escolha outro.");
    }

    private static ApiException barberUnavailable() {
        return ApiException.unprocessable("BARBER_UNAVAILABLE", "Este profissional não realiza o serviço escolhido.");
    }
}
