package br.com.barberflow.booking;

import br.com.barberflow.appointment.Appointment;
import br.com.barberflow.appointment.AppointmentService;
import br.com.barberflow.appointment.AppointmentService.AppointmentView;
import br.com.barberflow.appointment.AppointmentService.BookingRequest;
import br.com.barberflow.appointment.AppointmentService.CustomerAppointment;
import br.com.barberflow.appointment.AppointmentService.OnlineBooking;
import br.com.barberflow.appointment.AppointmentStatus;
import br.com.barberflow.appointment.AvailabilityService.Slot;
import br.com.barberflow.appointment.ManageTokenDirectory;
import br.com.barberflow.barber.Barber;
import br.com.barberflow.barber.BarberService;
import br.com.barberflow.barber.BarberService.BarberView;
import br.com.barberflow.catalog.CatalogService;
import br.com.barberflow.catalog.CatalogService.ServiceView;
import br.com.barberflow.customer.Customer;
import br.com.barberflow.customer.CustomerService;
import br.com.barberflow.media.MediaFile;
import br.com.barberflow.media.MediaService;
import br.com.barberflow.schedule.ScheduleService;
import br.com.barberflow.shared.error.ApiException;
import br.com.barberflow.shared.ratelimit.AttemptLimiter;
import br.com.barberflow.shared.validation.Phones;
import br.com.barberflow.tenant.PublicTenantDirectory;
import br.com.barberflow.tenant.Tenant;
import br.com.barberflow.tenant.TenantService;
import br.com.barberflow.tenant.TenantSettings;
import br.com.barberflow.shared.tenancy.TenantTransactions;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

/**
 * Página pública de agendamento ({@code /b/<slug>}) e link de gestão do cliente.
 *
 * <p>O tenant vem do slug, resolvido no servidor ({@link PublicTenantDirectory}); todo
 * o resto roda em {@code tx.inTenant(...)}, com o mesmo isolamento do painel. Nada
 * aqui expõe dados internos: telefone/e-mail de barbeiros, outros clientes e IDs de
 * usuários ficam de fora.
 */
@Service
public class PublicBookingService {

    // ---------------------------------------------------------------- respostas

    public record Address(String street, String number, String complement, String district, String city,
                          String state) {}

    public record BookingPolicy(int minAdvanceMinutes, int maxDaysAhead, int cancellationMinHours,
                                boolean autoConfirm, int slotIntervalMinutes) {}

    public record PublicService(UUID id, String name, String description, int priceCents, int durationMinutes,
                                Set<UUID> barberIds) {}

    public record PublicBarber(UUID id, String name, String bio, String photoUrl) {}

    public record PublicHours(int weekday, LocalTime start, LocalTime end) {}

    public record PublicBarbershop(String slug, String name, String description, String logoUrl, String phone,
                                   String whatsapp, Address address, String timezone, LocalDate today,
                                   BookingPolicy policy, List<PublicHours> businessHours,
                                   List<PublicService> services, List<PublicBarber> barbers) {}

    public record BookingForm(UUID serviceId, UUID barberId, LocalDate date, LocalTime time, String name,
                              String phone, boolean whatsappOptIn, String notes, UUID requestId) {}

    /** Resumo do agendamento visto pelo cliente. */
    public record CustomerBooking(String barbershopName, String barbershopSlug, String serviceName,
                                  String barberName, LocalDateTime startsAt, LocalDateTime endsAt, int priceCents,
                                  AppointmentStatus status, LocalDateTime cancellationDeadline, boolean canCancel,
                                  String customerName) {}

    public record Confirmation(CustomerBooking booking, String manageToken) {}

    public record PublicImage(String contentType, byte[] data) {}


    private final PublicTenantDirectory directory;
    private final ManageTokenDirectory manageTokens;
    private final TenantTransactions tx;
    private final TenantService tenants;
    private final CatalogService catalog;
    private final BarberService barbers;
    private final ScheduleService schedule;
    private final AppointmentService appointments;
    private final CustomerService customers;
    private final MediaService media;
    private final AttemptLimiter limiter;
    private final PublicBookingProperties limits;

    public PublicBookingService(PublicTenantDirectory directory, ManageTokenDirectory manageTokens,
                                TenantTransactions tx, TenantService tenants, CatalogService catalog,
                                BarberService barbers, ScheduleService schedule, AppointmentService appointments,
                                CustomerService customers, MediaService media, AttemptLimiter limiter,
                                PublicBookingProperties limits) {
        this.directory = directory;
        this.manageTokens = manageTokens;
        this.tx = tx;
        this.tenants = tenants;
        this.catalog = catalog;
        this.barbers = barbers;
        this.schedule = schedule;
        this.appointments = appointments;
        this.customers = customers;
        this.media = media;
        this.limiter = limiter;
        this.limits = limits;
    }

    // ---------------------------------------------------------------- página da barbearia

    public PublicBarbershop barbershop(String slug, String clientIp) {
        throttleBrowsing(clientIp);
        return inBarbershop(slug, () -> {
            Tenant tenant = tenants.current();
            TenantSettings settings = tenants.settings().settings();
            ZoneId zone = ZoneId.of(tenant.getTimezone());

            List<Barber> activeBarbers = barbers.list().stream().map(BarberView::barber)
                    .filter(Barber::isActive).toList();
            Set<UUID> activeIds = activeBarbers.stream().map(Barber::getId).collect(Collectors.toSet());
            List<PublicService> services = catalog.list().stream()
                    .filter(v -> v.service().isActive())
                    .map(v -> toPublic(v, activeIds))
                    .filter(s -> !s.barberIds().isEmpty())
                    .toList();
            Set<UUID> bookable = services.stream().flatMap(s -> s.barberIds().stream()).collect(Collectors.toSet());
            List<PublicBarber> publicBarbers = activeBarbers.stream().filter(b -> bookable.contains(b.getId()))
                    .map(b -> new PublicBarber(b.getId(), b.getName(), b.getBio(),
                            mediaUrl(tenant.getSlug(), b.getPhotoMediaId())))
                    .toList();
            List<PublicHours> hours = schedule.businessHours().stream()
                    .map(d -> new PublicHours(d.weekday().getValue(), d.hours().start(), d.hours().end()))
                    .toList();
            return new PublicBarbershop(tenant.getSlug(), tenant.getTradeName(), tenant.getDescription(),
                    mediaUrl(tenant.getSlug(), tenant.getLogoMediaId()), tenant.getPhone(), tenant.getWhatsapp(),
                    new Address(tenant.getAddressStreet(), tenant.getAddressNumber(), tenant.getAddressComplement(),
                            tenant.getAddressDistrict(), tenant.getCity(), tenant.getState()),
                    tenant.getTimezone(), LocalDate.now(zone),
                    new BookingPolicy(settings.getMinAdvanceMinutes(), settings.getMaxDaysAhead(),
                            settings.getCancellationMinHours(), settings.isAutoConfirmAppointments(),
                            settings.getSlotIntervalMinutes()),
                    hours, services, publicBarbers);
        });
    }

    public List<LocalTime> availability(String slug, UUID serviceId, UUID barberId, LocalDate date, String clientIp) {
        throttleBrowsing(clientIp);
        return inBarbershop(slug, () -> appointments.onlineAvailability(serviceId, barberId, date).stream()
                .map(Slot::time).toList());
    }

    /** Somente o logo e fotos de barbeiros ativos são públicos; qualquer outra imagem → 404. */
    public PublicImage image(String slug, UUID mediaId, String clientIp) {
        throttleBrowsing(clientIp);
        return inBarbershop(slug, () -> {
            Tenant tenant = tenants.current();
            boolean isLogo = mediaId.equals(tenant.getLogoMediaId());
            boolean isActivePhoto = barbers.list().stream().map(BarberView::barber)
                    .anyMatch(b -> b.isActive() && mediaId.equals(b.getPhotoMediaId()));
            if (!isLogo && !isActivePhoto) {
                throw ApiException.notFound("Imagem");
            }
            MediaFile file = media.get(mediaId);
            return new PublicImage(file.getContentType(), file.getData());
        });
    }

    // ---------------------------------------------------------------- marcação

    public Confirmation book(String slug, BookingForm form, String clientIp) {
        if (!limiter.tryConsume("booking:ip:" + clientIp, limits.bookingsPerIp(), limits.bookingWindow())) {
            throw tooMany();
        }
        UUID tenantId = directory.findActiveId(slug).orElseThrow(() -> ApiException.notFound("Barbearia"));
        String phone = Phones.requireBr(form.phone());
        if (!limiter.tryConsume("booking:phone:" + tenantId + ":" + phone, limits.bookingsPerPhone(), limits.bookingWindow())) {
            throw tooMany();
        }
        BookingRequest request = new BookingRequest(form.serviceId(), form.barberId(), form.date(), form.time(),
                form.notes(), form.requestId());
        Supplier<Confirmation> work = () -> tx.inTenant(tenantId, () -> {
            Customer customer = customers.findOrCreateForOnlineBooking(form.name(), phone, form.whatsappOptIn());
            OnlineBooking booking = appointments.bookOnline(customer, request);
            CustomerAppointment summary = appointments.forCustomer(booking.view().appointment().getId());
            return new Confirmation(toCustomerBooking(summary), booking.manageToken());
        });
        try {
            return work.get();
        } catch (DataIntegrityViolationException e) {
            // Primeiro agendamento simultâneo do mesmo telefone: o outro pedido criou o
            // cliente. Uma nova tentativa (transação nova) o encontra.
            if (!String.valueOf(e.getMostSpecificCause().getMessage()).contains("customers_phone_uk")) {
                throw e;
            }
            return work.get();
        }
    }

    // ---------------------------------------------------------------- link de gestão

    public CustomerBooking lookup(String token, String clientIp) {
        throttleLookup(clientIp);
        ManageTokenDirectory.Located located = locate(token);
        return tx.inTenant(located.tenantId(), () ->
                toCustomerBooking(appointments.forCustomer(located.appointmentId())));
    }

    public CustomerBooking cancel(String token, String reason, String clientIp) {
        throttleLookup(clientIp);
        ManageTokenDirectory.Located located = locate(token);
        return tx.inTenant(located.tenantId(), () ->
                toCustomerBooking(appointments.cancelByCustomer(located.appointmentId(), reason)));
    }

    // ---------------------------------------------------------------- apoio

    private <T> T inBarbershop(String slug, Supplier<T> work) {
        UUID tenantId = directory.findActiveId(slug).orElseThrow(() -> ApiException.notFound("Barbearia"));
        return tx.inTenant(tenantId, work);
    }

    private ManageTokenDirectory.Located locate(String token) {
        return manageTokens.find(token).filter(l -> directory.isActive(l.tenantId()))
                .orElseThrow(() -> ApiException.notFound("Agendamento"));
    }

    private CustomerBooking toCustomerBooking(CustomerAppointment c) {
        AppointmentView v = c.view();
        Appointment a = v.appointment();
        Tenant tenant = tenants.current();
        ZoneId zone = v.zone();
        return new CustomerBooking(tenant.getTradeName(), tenant.getSlug(), a.getServiceName(), v.barber().getName(),
                LocalDateTime.ofInstant(a.getStartsAt(), zone), LocalDateTime.ofInstant(a.getEndsAt(), zone),
                a.getPriceCents(), a.getStatus(), LocalDateTime.ofInstant(c.cancellationDeadline(), zone),
                c.canCancel(), v.customer().getName());
    }

    private static PublicService toPublic(ServiceView v, Set<UUID> activeBarbers) {
        Set<UUID> ids = v.barberIds().stream().filter(activeBarbers::contains).collect(Collectors.toSet());
        return new PublicService(v.service().getId(), v.service().getName(), v.service().getDescription(),
                v.service().getPriceCents(), v.service().getDurationMinutes(), ids);
    }

    static String mediaUrl(String slug, UUID mediaId) {
        return mediaId == null ? null : "/api/public/barbershops/" + slug + "/media/" + mediaId;
    }

    private void throttleBrowsing(String clientIp) {
        if (!limiter.tryConsume("public:ip:" + clientIp, limits.browsePerIp(), limits.browseWindow())) {
            throw tooMany();
        }
    }

    private void throttleLookup(String clientIp) {
        if (!limiter.tryConsume("manage:ip:" + clientIp, limits.lookupsPerIp(), limits.lookupWindow())) {
            throw tooMany();
        }
    }

    private static ApiException tooMany() {
        return ApiException.tooManyRequests("Muitas tentativas. Aguarde alguns minutos e tente novamente.");
    }
}
