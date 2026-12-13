package br.com.barberflow.privacy;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Pedido de exclusão de dados feito pelo cliente, com o link do agendamento (sem login). */
@RestController
@RequestMapping("/api/public")
@Tag(name = "Agendamento público")
public class PublicPrivacyController {

    private final PrivacyService service;

    public PublicPrivacyController(PrivacyService service) {
        this.service = service;
    }

    @PostMapping("/appointments/data-deletion")
    @ResponseStatus(HttpStatus.ACCEPTED)
    @Operation(summary = "Pede à barbearia a exclusão dos dados pessoais do cliente do link")
    public void request(@Valid @RequestBody TokenBody body, HttpServletRequest http) {
        service.requestFromManageLink(body.token(), http.getRemoteAddr());
    }

    public record TokenBody(@NotBlank @Size(max = 100) String token) {}
}
