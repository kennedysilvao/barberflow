package br.com.barberflow.auth;

import br.com.barberflow.auth.MeService.MeResponse;
import br.com.barberflow.auth.RegistrationService.RegistrationCommand;
import br.com.barberflow.auth.security.SessionEstablisher;
import br.com.barberflow.shared.security.AuthenticatedUser;
import br.com.barberflow.shared.security.CurrentUser;
import br.com.barberflow.team.InvitationAcceptance;
import br.com.barberflow.team.InvitationAcceptance.InvitationPreview;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
@Tag(name = "Autenticação")
public class AuthController {

    private final LoginService loginService;
    private final RegistrationService registrationService;
    private final PasswordResetService passwordResetService;
    private final PasswordChangeService passwordChangeService;
    private final SessionEstablisher sessionEstablisher;
    private final MeService meService;
    private final InvitationAcceptance invitationAcceptance;
    private final PasswordEncoder passwordEncoder;

    public AuthController(LoginService loginService, RegistrationService registrationService,
                          PasswordResetService passwordResetService, PasswordChangeService passwordChangeService,
                          SessionEstablisher sessionEstablisher, MeService meService,
                          InvitationAcceptance invitationAcceptance, PasswordEncoder passwordEncoder) {
        this.loginService = loginService;
        this.registrationService = registrationService;
        this.passwordResetService = passwordResetService;
        this.passwordChangeService = passwordChangeService;
        this.sessionEstablisher = sessionEstablisher;
        this.meService = meService;
        this.invitationAcceptance = invitationAcceptance;
        this.passwordEncoder = passwordEncoder;
    }

    @GetMapping("/auth/csrf")
    @Operation(summary = "Garante o cookie XSRF-TOKEN e devolve o token CSRF atual")
    public CsrfResponse csrf(CsrfToken token) {
        return new CsrfResponse(token.getHeaderName(), token.getToken());
    }

    @PostMapping("/auth/register")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Cadastra uma nova barbearia e seu proprietário, já autenticando a sessão")
    public MeResponse register(@Valid @RequestBody RegisterRequest req,
                               HttpServletRequest request, HttpServletResponse response) {
        AuthenticatedUser user = registrationService.register(new RegistrationCommand(
                req.barbershopName(), req.slug(), req.phone(), req.ownerName(), req.email(), req.password()));
        sessionEstablisher.establish(user, request, response);
        return meService.describe(user);
    }

    @PostMapping("/auth/login")
    @Operation(summary = "Autentica com e-mail e senha e inicia a sessão (cookie HttpOnly)")
    public MeResponse login(@Valid @RequestBody LoginRequest req,
                            HttpServletRequest request, HttpServletResponse response) {
        AuthenticatedUser user = loginService.login(req.email(), req.password(), request.getRemoteAddr());
        sessionEstablisher.establish(user, request, response);
        return meService.describe(user);
    }

    @PostMapping("/auth/password/forgot")
    @ResponseStatus(HttpStatus.ACCEPTED)
    @Operation(summary = "Solicita o e-mail de redefinição de senha (resposta idêntica exista ou não a conta)")
    public void forgotPassword(@Valid @RequestBody ForgotPasswordRequest req) {
        passwordResetService.requestReset(req.email());
    }

    @PostMapping("/auth/password/reset")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Redefine a senha usando o token recebido por e-mail")
    public void resetPassword(@Valid @RequestBody ResetPasswordRequest req) {
        passwordResetService.resetPassword(req.token(), req.newPassword());
    }

    @PostMapping("/auth/password/change")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Altera a senha do usuário autenticado e encerra suas outras sessões")
    public void changePassword(@Valid @RequestBody ChangePasswordRequest req, HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        passwordChangeService.change(req.currentPassword(), req.newPassword(), session == null ? null : session.getId());
    }

    @PostMapping("/auth/invitations/preview")
    @Operation(summary = "Dados de um convite da equipe (barbearia, nome, e-mail e perfil)")
    public InvitationPreview previewInvitation(@Valid @RequestBody InvitationTokenRequest req) {
        return invitationAcceptance.preview(req.token());
    }

    @PostMapping("/auth/invitations/accept")
    @Operation(summary = "Aceita o convite: cria a conta com a senha escolhida e inicia a sessão")
    public MeResponse acceptInvitation(@Valid @RequestBody AcceptInvitationRequest req,
                                       HttpServletRequest request, HttpServletResponse response) {
        InvitationPreview invitation = invitationAcceptance.preview(req.token());
        PasswordPolicy.validate(req.password(), invitation.email());
        AuthenticatedUser user = invitationAcceptance.accept(req.token(), passwordEncoder.encode(req.password()));
        sessionEstablisher.establish(user, request, response);
        return meService.describe(user);
    }

    @GetMapping("/me")
    @Operation(summary = "Usuário autenticado, barbearia ativa e permissões")
    public MeResponse me() {
        return meService.describe(CurrentUser.require());
    }

    public record CsrfResponse(String headerName, String token) {}

    public record RegisterRequest(
            @NotBlank(message = "Informe o nome da barbearia.") @Size(max = 120) String barbershopName,
            @NotBlank(message = "Informe o endereço da página.") @Size(max = 50) String slug,
            @Size(max = 20) String phone,
            @NotBlank(message = "Informe seu nome.") @Size(max = 120) String ownerName,
            @NotBlank(message = "Informe o e-mail.") @Email(message = "E-mail inválido.") @Size(max = 254) String email,
            @NotBlank(message = "Informe a senha.") @Size(max = 128) String password,
            @AssertTrue(message = "É necessário aceitar os termos de uso e a política de privacidade.") boolean acceptTerms) {}

    public record LoginRequest(
            @NotBlank(message = "Informe o e-mail.") @Size(max = 254) String email,
            @NotBlank(message = "Informe a senha.") @Size(max = 128) String password) {}

    public record ForgotPasswordRequest(
            @NotBlank(message = "Informe o e-mail.") @Email(message = "E-mail inválido.") @Size(max = 254) String email) {}

    public record ResetPasswordRequest(
            @NotBlank @Size(max = 100) String token,
            @NotBlank(message = "Informe a nova senha.") @Size(max = 128) String newPassword) {}

    public record InvitationTokenRequest(@NotBlank @Size(max = 100) String token) {}

    public record AcceptInvitationRequest(
            @NotBlank @Size(max = 100) String token,
            @NotBlank(message = "Informe a senha.") @Size(max = 128) String password,
            @AssertTrue(message = "É necessário aceitar os termos de uso e a política de privacidade.") boolean acceptTerms) {}

    public record ChangePasswordRequest(
            @NotBlank(message = "Informe a senha atual.") @Size(max = 128) String currentPassword,
            @NotBlank(message = "Informe a nova senha.") @Size(max = 128) String newPassword) {}
}
