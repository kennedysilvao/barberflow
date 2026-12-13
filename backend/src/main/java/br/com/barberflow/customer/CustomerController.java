package br.com.barberflow.customer;

import br.com.barberflow.shared.error.ApiException;
import br.com.barberflow.shared.validation.Normalize;
import br.com.barberflow.shared.validation.Phones;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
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
 * Cadastro de clientes. Restrito a quem gerencia clientes; o barbeiro vê apenas
 * nome, telefone e observações dos clientes dos próprios agendamentos.
 */
@RestController
@RequestMapping("/api/customers")
@Tag(name = "Clientes")
@PreAuthorize("hasAuthority('CUSTOMERS_MANAGE')")
public class CustomerController {

    private static final int MAX_PAGE_SIZE = 100;

    private final CustomerService service;

    public CustomerController(CustomerService service) {
        this.service = service;
    }

    @GetMapping
    @Operation(summary = "Lista e pesquisa clientes por nome ou telefone")
    public PageResponse list(@RequestParam(required = false) String q,
                             @RequestParam(defaultValue = "0") int page,
                             @RequestParam(defaultValue = "20") int size) {
        PageRequest request = PageRequest.of(Math.max(page, 0), Math.clamp(size, 1, MAX_PAGE_SIZE));
        Page<Customer> result = service.search(q, request);
        return new PageResponse(result.getContent().stream().map(CustomerResponse::of).toList(),
                result.getNumber(), result.getSize(), result.getTotalElements());
    }

    @GetMapping("/{id}")
    @Operation(summary = "Detalha um cliente")
    public CustomerResponse get(@PathVariable UUID id) {
        return CustomerResponse.of(service.require(id));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Cadastra um cliente (telefone único na barbearia)")
    public CustomerResponse create(@Valid @RequestBody CustomerRequest req) {
        return CustomerResponse.of(service.create(req.toProfile(), req.optIn()));
    }

    @PutMapping("/{id}")
    @Operation(summary = "Atualiza um cliente")
    public CustomerResponse update(@PathVariable UUID id, @Valid @RequestBody CustomerRequest req) {
        return CustomerResponse.of(service.update(id, req.toProfile(), req.optIn()));
    }

    public record CustomerRequest(
            @NotBlank(message = "Informe o nome.") @Size(max = 120, message = "Use no máximo 120 caracteres.") String name,
            @NotBlank(message = "Informe o telefone.") @Size(max = 25) String phone,
            @Email(message = "E-mail inválido.") @Size(max = 254) String email,
            @PastOrPresent(message = "Data de nascimento inválida.") LocalDate birthDate,
            @Size(max = 1000, message = "Use no máximo 1000 caracteres.") String notes,
            Boolean whatsappOptIn) {

        boolean optIn() {
            return Boolean.TRUE.equals(whatsappOptIn);
        }

        CustomerProfile toProfile() {
            if (birthDate != null && birthDate.isBefore(LocalDate.of(1900, 1, 1))) {
                throw ApiException.unprocessable("INVALID_BIRTH_DATE", "Data de nascimento inválida.");
            }
            return new CustomerProfile(Normalize.text(name), Phones.requireBr(phone), Normalize.email(email),
                    birthDate, Normalize.text(notes));
        }
    }


    public record CustomerResponse(UUID id, String name, String phone, String email, LocalDate birthDate,
                                   String notes, boolean whatsappOptIn, Instant whatsappOptInAt,
                                   ConsentSource whatsappOptInSource, Instant createdAt, Instant anonymizedAt) {
        public static CustomerResponse of(Customer c) {
            return new CustomerResponse(c.getId(), c.getName(), c.getPhone(), c.getEmail(), c.getBirthDate(),
                    c.getNotes(), c.isWhatsappOptIn(), c.getWhatsappOptInAt(), c.getWhatsappOptInSource(),
                    c.getCreatedAt(), c.getAnonymizedAt());
        }
    }

    public record PageResponse(List<CustomerResponse> items, int page, int size, long total) {}
}
