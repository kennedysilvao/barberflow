package br.com.barberflow.booking;

import br.com.barberflow.booking.PublicBookingService.BookingForm;
import br.com.barberflow.booking.PublicBookingService.Confirmation;
import br.com.barberflow.booking.PublicBookingService.CustomerBooking;
import br.com.barberflow.booking.PublicBookingService.PublicBarbershop;
import br.com.barberflow.booking.PublicBookingService.PublicImage;
import br.com.barberflow.shared.validation.Normalize;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Rotas públicas (sem login) da página de agendamento e do link de gestão do
 * cliente. Limitadas por IP e por telefone. O token de gestão trafega somente no
 * corpo das requisições, nunca na URL (não aparece em logs nem no Referer).
 */
@RestController
@RequestMapping("/api/public")
@Tag(name = "Agendamento online (público)")
public class PublicBookingController {

    private final PublicBookingService service;

    public PublicBookingController(PublicBookingService service) {
        this.service = service;
    }

    @GetMapping("/barbershops/{slug}")
    @Operation(summary = "Dados públicos da barbearia: serviços, barbeiros, horários e regras")
    public PublicBarbershop barbershop(@PathVariable String slug, HttpServletRequest http) {
        return service.barbershop(slug, http.getRemoteAddr());
    }

    @GetMapping("/barbershops/{slug}/availability")
    @Operation(summary = "Horários livres do serviço na data (barbeiro opcional = qualquer profissional)")
    public AvailabilityResponse availability(@PathVariable String slug, @RequestParam UUID serviceId,
                                             @RequestParam(required = false) UUID barberId,
                                             @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
                                             HttpServletRequest http) {
        return new AvailabilityResponse(date, service.availability(slug, serviceId, barberId, date, http.getRemoteAddr()));
    }

    @GetMapping("/barbershops/{slug}/media/{id}")
    @Operation(summary = "Logo da barbearia ou foto de barbeiro ativo")
    public ResponseEntity<byte[]> image(@PathVariable String slug, @PathVariable UUID id, HttpServletRequest http) {
        PublicImage image = service.image(slug, id, http.getRemoteAddr());
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(image.contentType()))
                .cacheControl(CacheControl.maxAge(Duration.ofDays(1)).cachePublic())
                .header("Content-Disposition", "inline")
                .header("Content-Security-Policy", "default-src 'none'; sandbox")
                .body(image.data());
    }

    @PostMapping("/barbershops/{slug}/appointments")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Marca um horário (sem conta). Devolve o token do link de gestão")
    public Confirmation book(@PathVariable String slug, @Valid @RequestBody BookingBody body, HttpServletRequest http) {
        return service.book(slug, body.toForm(), http.getRemoteAddr());
    }

    @PostMapping("/appointments/lookup")
    @Operation(summary = "Consulta o agendamento pelo token do link de gestão")
    public CustomerBooking lookup(@Valid @RequestBody TokenBody body, HttpServletRequest http) {
        return service.lookup(body.token(), http.getRemoteAddr());
    }

    @PostMapping("/appointments/cancel")
    @Operation(summary = "Cancela pelo link de gestão, respeitando a antecedência da barbearia")
    public CustomerBooking cancel(@Valid @RequestBody CancelBody body, HttpServletRequest http) {
        return service.cancel(body.token(), Normalize.text(body.reason()), http.getRemoteAddr());
    }

    public record AvailabilityResponse(LocalDate date, List<LocalTime> times) {}

    public record BookingBody(
            @NotNull(message = "Escolha o serviço.") UUID serviceId,
            UUID barberId,
            @NotNull(message = "Escolha a data.") LocalDate date,
            @NotNull(message = "Escolha o horário.") LocalTime time,
            @NotBlank(message = "Informe seu nome.") @Size(max = 120, message = "Use no máximo 120 caracteres.") String name,
            @NotBlank(message = "Informe seu telefone.") @Size(max = 25) String phone,
            @NotBlank(message = "Informe seu e-mail.") @Email(message = "E-mail inválido.")
            @Size(max = 254, message = "Use no máximo 254 caracteres.") String email,
            @Size(max = 300, message = "Use no máximo 300 caracteres.") String notes,
            @NotNull(message = "Recarregue a página e tente novamente.") UUID requestId) {

        BookingForm toForm() {
            return new BookingForm(serviceId, barberId, date, time, Normalize.text(name), phone, Normalize.email(email),
                    Normalize.text(notes), requestId);
        }
    }

    public record TokenBody(@NotBlank @Size(max = 100) String token) {}

    public record CancelBody(@NotBlank @Size(max = 100) String token,
                             @Size(max = 300, message = "Use no máximo 300 caracteres.") String reason) {}
}
