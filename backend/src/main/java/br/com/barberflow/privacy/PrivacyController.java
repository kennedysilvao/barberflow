package br.com.barberflow.privacy;

import br.com.barberflow.customer.Customer;
import br.com.barberflow.shared.validation.Normalize;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Solicitações de exclusão de dados de clientes. Somente o proprietário. */
@RestController
@RequestMapping("/api/privacy")
@Tag(name = "LGPD")
@PreAuthorize("hasAuthority('CUSTOMER_DATA_ERASE')")
public class PrivacyController {

    private final PrivacyService service;

    public PrivacyController(PrivacyService service) {
        this.service = service;
    }

    @GetMapping("/requests")
    @Operation(summary = "Solicitações de exclusão (por padrão, todas; filtre por status)")
    public List<RequestResponse> list(@RequestParam(required = false) DeletionRequestStatus status) {
        return service.list(status).stream().map(RequestResponse::of).toList();
    }

    @PostMapping("/customers/{customerId}/anonymize")
    @Operation(summary = "Exclui os dados pessoais do cliente (irreversível)")
    public RequestResponse anonymize(@PathVariable UUID customerId) {
        return RequestResponse.of(service.anonymize(customerId));
    }

    @PostMapping("/requests/{id}/reject")
    @Operation(summary = "Recusa a solicitação, com o motivo legal para manter os dados")
    public RequestResponse reject(@PathVariable UUID id, @Valid @RequestBody RejectRequest body) {
        return RequestResponse.of(service.reject(id, Normalize.text(body.reason())));
    }

    public record RejectRequest(
            @NotBlank(message = "Informe o motivo.") @Size(max = 300, message = "Use no máximo 300 caracteres.")
            String reason) {}

    public record RequestResponse(UUID id, UUID customerId, String customerName, boolean customerAnonymized,
                                  DeletionRequestSource source, DeletionRequestStatus status, Instant requestedAt,
                                  Instant resolvedAt, String resolutionNote) {
        static RequestResponse of(PrivacyService.RequestView v) {
            var r = v.request();
            Customer c = v.customer();
            return new RequestResponse(r.getId(), r.getCustomerId(), c == null ? null : c.getName(),
                    c != null && c.isAnonymized(), r.getSource(), r.getStatus(), r.getRequestedAt(),
                    r.getResolvedAt(), r.getResolutionNote());
        }
    }
}
