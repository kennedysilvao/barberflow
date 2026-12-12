package br.com.barberflow.appointment;

import br.com.barberflow.appointment.AppointmentService.AppointmentDetail;
import br.com.barberflow.appointment.AppointmentService.AppointmentView;
import br.com.barberflow.appointment.AppointmentService.BookingRequest;
import br.com.barberflow.appointment.AppointmentService.ChangeRequest;
import br.com.barberflow.appointment.AvailabilityService.Slot;
import br.com.barberflow.media.MediaService;
import br.com.barberflow.shared.validation.Normalize;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Agenda da barbearia. Datas e horários trafegam na hora local da barbearia
 * ({@code yyyy-MM-dd}, {@code HH:mm}); o fuso vem das configurações.
 */
@RestController
@RequestMapping("/api")
@Tag(name = "Agendamentos")
@PreAuthorize("hasAnyRole('OWNER', 'MANAGER', 'BARBER')")
public class AppointmentController {

    private final AppointmentService service;

    public AppointmentController(AppointmentService service) {
        this.service = service;
    }

    @GetMapping("/appointments")
    @PreAuthorize("hasAuthority('APPOINTMENTS_OWN')")
    @Operation(summary = "Agendamentos do período (o barbeiro vê somente os próprios)")
    public List<AppointmentResponse> list(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) UUID barberId) {
        return service.list(from, to, barberId).stream().map(AppointmentResponse::of).toList();
    }

    @GetMapping("/appointments/{id}")
    @PreAuthorize("hasAuthority('APPOINTMENTS_OWN')")
    @Operation(summary = "Detalha um agendamento com o histórico de mudanças")
    public AppointmentDetailResponse get(@PathVariable UUID id) {
        return AppointmentDetailResponse.of(service.detail(id));
    }

    @GetMapping("/appointments/availability")
    @PreAuthorize("hasAuthority('APPOINTMENTS_MANAGE')")
    @Operation(summary = "Horários livres para marcar ou remarcar pelo painel")
    public List<SlotResponse> availability(
            @RequestParam UUID serviceId,
            @RequestParam(required = false) UUID barberId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(required = false) UUID ignoreAppointmentId) {
        return service.staffAvailability(serviceId, barberId, date, ignoreAppointmentId).stream()
                .map(SlotResponse::of).toList();
    }

    @PostMapping("/appointments")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('APPOINTMENTS_MANAGE')")
    @Operation(summary = "Cria um agendamento para um cliente cadastrado (sempre confirmado)")
    public AppointmentResponse create(@Valid @RequestBody CreateRequest req) {
        return AppointmentResponse.of(service.bookByStaff(req.customerId(), new BookingRequest(req.serviceId(),
                req.barberId(), req.date(), req.time(), Normalize.text(req.notes()), req.idempotencyKey())));
    }

    @PutMapping("/appointments/{id}")
    @PreAuthorize("hasAuthority('APPOINTMENTS_MANAGE')")
    @Operation(summary = "Remarca ou edita um agendamento (serviço, barbeiro, data, horário, observações)")
    public AppointmentResponse update(@PathVariable UUID id, @Valid @RequestBody UpdateRequest req) {
        return AppointmentResponse.of(service.change(id, new ChangeRequest(req.serviceId(), req.barberId(),
                req.date(), req.time(), Normalize.text(req.notes()))));
    }

    @PostMapping("/appointments/{id}/status")
    @PreAuthorize("hasAuthority('APPOINTMENTS_OWN')")
    @Operation(summary = "Confirma, conclui, marca falta ou cancela")
    public AppointmentResponse changeStatus(@PathVariable UUID id, @Valid @RequestBody StatusRequest req) {
        return AppointmentResponse.of(service.changeStatus(id, req.status(), Normalize.text(req.reason())));
    }

    @GetMapping("/customers/{customerId}/appointments")
    @PreAuthorize("hasAuthority('CUSTOMERS_MANAGE')")
    @Operation(summary = "Histórico de agendamentos do cliente")
    public List<AppointmentResponse> customerHistory(@PathVariable UUID customerId) {
        return service.customerHistory(customerId).stream().map(AppointmentResponse::of).toList();
    }

    // ---------------------------------------------------------------- DTOs

    public record CreateRequest(
            @NotNull(message = "Informe o cliente.") UUID customerId,
            @NotNull(message = "Informe o serviço.") UUID serviceId,
            UUID barberId,
            @NotNull(message = "Informe a data.") LocalDate date,
            @NotNull(message = "Informe o horário.") LocalTime time,
            @Size(max = 1000, message = "Use no máximo 1000 caracteres.") String notes,
            UUID idempotencyKey) {}

    public record UpdateRequest(
            @NotNull(message = "Informe o serviço.") UUID serviceId,
            @NotNull(message = "Informe o barbeiro.") UUID barberId,
            @NotNull(message = "Informe a data.") LocalDate date,
            @NotNull(message = "Informe o horário.") LocalTime time,
            @Size(max = 1000, message = "Use no máximo 1000 caracteres.") String notes) {}

    public record StatusRequest(
            @NotNull(message = "Informe o status.") AppointmentStatus status,
            @Size(max = 300, message = "Use no máximo 300 caracteres.") String reason) {}

    public record SlotResponse(LocalTime time, List<UUID> barberIds) {
        static SlotResponse of(Slot s) {
            return new SlotResponse(s.time(), s.barberIds());
        }
    }

    public record CustomerSummary(UUID id, String name, String phone) {}

    public record BarberSummary(UUID id, String name, String photoUrl) {}

    public record AppointmentResponse(UUID id, AppointmentStatus status, AppointmentSource source,
                                      LocalDateTime startsAt, LocalDateTime endsAt, UUID serviceId,
                                      String serviceName, int priceCents, int durationMinutes, String notes,
                                      CustomerSummary customer, BarberSummary barber, String cancellationReason,
                                      Actor cancelledBy, Instant createdAt) {
        static AppointmentResponse of(AppointmentView v) {
            Appointment a = v.appointment();
            return new AppointmentResponse(a.getId(), a.getStatus(), a.getSource(), local(a.getStartsAt(), v.zone()),
                    local(a.getEndsAt(), v.zone()), a.getServiceId(), a.getServiceName(), a.getPriceCents(),
                    a.getDurationMinutes(), a.getNotes(),
                    new CustomerSummary(v.customer().getId(), v.customer().getName(), v.customer().getPhone()),
                    new BarberSummary(v.barber().getId(), v.barber().getName(), MediaService.url(v.barber().getPhotoMediaId())),
                    a.getCancellationReason(), a.getCancelledBy(), a.getCreatedAt());
        }
    }

    public record HistoryResponse(HistoryEvent event, AppointmentStatus fromStatus, AppointmentStatus toStatus,
                                  LocalDateTime previousStartsAt, UUID previousBarberId, Actor actor,
                                  String reason, LocalDateTime at) {}

    public record AppointmentDetailResponse(AppointmentResponse appointment, String customerNotes,
                                            List<HistoryResponse> history) {
        static AppointmentDetailResponse of(AppointmentDetail d) {
            ZoneId zone = d.view().zone();
            List<HistoryResponse> history = d.history().stream().map(h -> new HistoryResponse(h.getEvent(),
                    h.getFromStatus(), h.getToStatus(),
                    h.getPreviousStartsAt() == null ? null : local(h.getPreviousStartsAt(), zone),
                    h.getPreviousBarberId(), h.getActorType(), h.getReason(), local(h.getCreatedAt(), zone))).toList();
            return new AppointmentDetailResponse(AppointmentResponse.of(d.view()), d.view().customer().getNotes(), history);
        }
    }

    static LocalDateTime local(Instant instant, ZoneId zone) {
        return LocalDateTime.ofInstant(instant, zone);
    }
}
