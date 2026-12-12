package br.com.barberflow.barber;

import br.com.barberflow.barber.BarberService.BarberView;
import br.com.barberflow.media.MediaService;
import br.com.barberflow.shared.error.ApiException;
import br.com.barberflow.shared.validation.Normalize;
import br.com.barberflow.shared.validation.Phones;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/barbers")
@Tag(name = "Barbeiros")
@PreAuthorize("hasAnyRole('OWNER', 'MANAGER', 'BARBER')")
public class BarberController {

    private final BarberService service;

    public BarberController(BarberService service) {
        this.service = service;
    }

    @GetMapping
    @Operation(summary = "Lista os barbeiros da barbearia atual")
    public List<BarberResponse> list() {
        return service.list().stream().map(BarberResponse::of).toList();
    }

    @GetMapping("/{id}")
    @Operation(summary = "Detalha um barbeiro")
    public BarberResponse get(@PathVariable UUID id) {
        return BarberResponse.of(service.get(id));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('BARBERS_MANAGE')")
    @Operation(summary = "Cadastra um barbeiro (a jornada inicial copia o horário de funcionamento)")
    public BarberResponse create(@Valid @RequestBody BarberRequest req) {
        return BarberResponse.of(service.create(req.toProfile(), req.memberId()));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('BARBERS_MANAGE')")
    @Operation(summary = "Atualiza os dados de um barbeiro")
    public BarberResponse update(@PathVariable UUID id, @Valid @RequestBody BarberRequest req) {
        return BarberResponse.of(service.update(id, req.toProfile(), req.memberId()));
    }

    @PutMapping("/{id}/status")
    @PreAuthorize("hasAuthority('BARBERS_MANAGE')")
    @Operation(summary = "Ativa ou desativa um barbeiro")
    public BarberResponse changeStatus(@PathVariable UUID id, @Valid @RequestBody StatusRequest req) {
        return BarberResponse.of(service.changeStatus(id, req.status()));
    }

    @PutMapping(path = "/{id}/photo", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAuthority('BARBERS_MANAGE')")
    @Operation(summary = "Envia a foto do barbeiro (PNG ou JPEG, até 5 MB)")
    public BarberResponse uploadPhoto(@PathVariable UUID id, @RequestPart("file") MultipartFile file) {
        return BarberResponse.of(service.replacePhoto(id, file));
    }

    @DeleteMapping("/{id}/photo")
    @PreAuthorize("hasAuthority('BARBERS_MANAGE')")
    @Operation(summary = "Remove a foto do barbeiro")
    public BarberResponse removePhoto(@PathVariable UUID id) {
        return BarberResponse.of(service.removePhoto(id));
    }

    public record BarberRequest(
            @NotBlank(message = "Informe o nome.") @Size(max = 120, message = "Use no máximo 120 caracteres.") String name,
            @NotBlank(message = "Informe o telefone.") @Size(max = 25) String phone,
            @Email(message = "E-mail inválido.") @Size(max = 254) String email,
            @Size(max = 500, message = "Use no máximo 500 caracteres.") String bio,
            UUID memberId) {

        BarberProfile toProfile() {
            String normalizedPhone = Phones.normalizeBr(phone).orElseThrow(() ->
                    ApiException.unprocessable("INVALID_PHONE", "Telefone inválido. Informe DDD e número."));
            return new BarberProfile(Normalize.text(name), normalizedPhone, Normalize.email(email), Normalize.text(bio));
        }
    }

    public record StatusRequest(@NotNull(message = "Informe a situação.") BarberStatus status) {}

    public record MemberSummary(UUID id, String fullName, String email) {}

    public record BarberResponse(UUID id, String name, String phone, String email, String bio, String photoUrl,
                                 BarberStatus status, MemberSummary member, Instant createdAt) {
        static BarberResponse of(BarberView v) {
            Barber b = v.barber();
            MemberSummary member = v.member() == null ? null
                    : new MemberSummary(v.member().getId(), v.member().getUser().getFullName(), v.member().getUser().getEmail());
            return new BarberResponse(b.getId(), b.getName(), b.getPhone(), b.getEmail(), b.getBio(),
                    MediaService.url(b.getPhotoMediaId()), b.getStatus(), member, b.getCreatedAt());
        }
    }
}
