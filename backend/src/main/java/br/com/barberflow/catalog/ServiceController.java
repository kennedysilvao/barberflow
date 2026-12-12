package br.com.barberflow.catalog;

import br.com.barberflow.catalog.CatalogService.ServiceView;
import br.com.barberflow.shared.error.ApiException;
import br.com.barberflow.shared.validation.Normalize;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
@Tag(name = "Serviços")
@PreAuthorize("hasAnyRole('OWNER', 'MANAGER', 'BARBER')")
public class ServiceController {

    private final CatalogService catalog;

    public ServiceController(CatalogService catalog) {
        this.catalog = catalog;
    }

    @GetMapping("/services")
    @Operation(summary = "Lista os serviços da barbearia atual, com os barbeiros habilitados")
    public List<ServiceResponse> list() {
        return catalog.list().stream().map(ServiceResponse::of).toList();
    }

    @GetMapping("/services/{id}")
    @Operation(summary = "Detalha um serviço")
    public ServiceResponse get(@PathVariable UUID id) {
        return ServiceResponse.of(catalog.get(id));
    }

    @PostMapping("/services")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('SERVICES_MANAGE')")
    @Operation(summary = "Cadastra um serviço")
    public ServiceResponse create(@Valid @RequestBody ServiceRequest req) {
        return ServiceResponse.of(catalog.create(req.toDetails(), req.barberIds()));
    }

    @PutMapping("/services/{id}")
    @PreAuthorize("hasAuthority('SERVICES_MANAGE')")
    @Operation(summary = "Atualiza um serviço e os barbeiros que o executam")
    public ServiceResponse update(@PathVariable UUID id, @Valid @RequestBody ServiceRequest req) {
        return ServiceResponse.of(catalog.update(id, req.toDetails(), req.barberIds()));
    }

    @PutMapping("/services/{id}/status")
    @PreAuthorize("hasAuthority('SERVICES_MANAGE')")
    @Operation(summary = "Ativa ou desativa um serviço")
    public ServiceResponse changeStatus(@PathVariable UUID id, @Valid @RequestBody StatusRequest req) {
        return ServiceResponse.of(catalog.changeStatus(id, req.status()));
    }

    @GetMapping("/barbers/{barberId}/services")
    @Operation(summary = "IDs dos serviços que o barbeiro executa")
    public BarberServicesResponse servicesOf(@PathVariable UUID barberId) {
        return new BarberServicesResponse(catalog.servicesOf(barberId));
    }

    @PutMapping("/barbers/{barberId}/services")
    @PreAuthorize("hasAuthority('BARBERS_MANAGE')")
    @Operation(summary = "Define os serviços que o barbeiro executa")
    public BarberServicesResponse replaceServicesOf(@PathVariable UUID barberId,
                                                   @Valid @RequestBody BarberServicesRequest req) {
        return new BarberServicesResponse(catalog.replaceServicesOf(barberId, req.serviceIds()));
    }

    public record ServiceRequest(
            @NotBlank(message = "Informe o nome do serviço.") @Size(max = 80, message = "Use no máximo 80 caracteres.") String name,
            @Size(max = 500, message = "Use no máximo 500 caracteres.") String description,
            @NotNull(message = "Informe o preço.") @Min(value = 0, message = "O preço não pode ser negativo.")
            @Max(value = 10_000_000, message = "Preço acima do permitido.") Integer priceCents,
            @NotNull(message = "Informe a duração.") @Min(value = 5, message = "Duração mínima de 5 minutos.")
            @Max(value = 480, message = "Duração máxima de 8 horas.") Integer durationMinutes,
            @NotNull @Size(max = 200) Set<@NotNull UUID> barberIds) {

        ServiceDetails toDetails() {
            if (durationMinutes % 5 != 0) {
                throw ApiException.unprocessable("INVALID_DURATION",
                        "A duração deve ser múltipla de 5 minutos.");
            }
            return new ServiceDetails(Normalize.text(name), Normalize.text(description), priceCents, durationMinutes);
        }
    }

    public record StatusRequest(@NotNull(message = "Informe a situação.") ServiceStatus status) {}

    public record BarberServicesRequest(@NotNull @Size(max = 200) Set<@NotNull UUID> serviceIds) {}

    public record BarberServicesResponse(Set<UUID> serviceIds) {}

    public record ServiceResponse(UUID id, String name, String description, int priceCents, int durationMinutes,
                                  ServiceStatus status, Set<UUID> barberIds, Instant createdAt) {
        static ServiceResponse of(ServiceView v) {
            ServiceOffering s = v.service();
            return new ServiceResponse(s.getId(), s.getName(), s.getDescription(), s.getPriceCents(),
                    s.getDurationMinutes(), s.getStatus(), v.barberIds(), s.getCreatedAt());
        }
    }
}
