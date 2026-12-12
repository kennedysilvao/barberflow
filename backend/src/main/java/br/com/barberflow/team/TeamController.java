package br.com.barberflow.team;

import br.com.barberflow.shared.validation.Normalize;
import br.com.barberflow.team.TeamService.InviteCommand;
import br.com.barberflow.user.MembershipStatus;
import br.com.barberflow.user.TenantRole;
import br.com.barberflow.user.TenantUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Equipe (usuários vinculados) e convites da barbearia atual. */
@RestController
@RequestMapping("/api/team")
@Tag(name = "Equipe")
@PreAuthorize("hasAuthority('TEAM_VIEW')")
public class TeamController {

    private final TeamService team;
    private final Clock clock;

    public TeamController(TeamService team, Clock clock) {
        this.team = team;
        this.clock = clock;
    }

    @GetMapping
    @Operation(summary = "Lista os membros da equipe da barbearia atual")
    public List<MemberResponse> list() {
        return team.list().stream().map(MemberResponse::of).toList();
    }

    @GetMapping("/{id}")
    @Operation(summary = "Detalha um membro da equipe")
    public MemberResponse get(@PathVariable UUID id) {
        return MemberResponse.of(team.get(id));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('TEAM_MANAGE')")
    @Operation(summary = "Altera perfil e situação de um membro (exceto o proprietário)")
    public MemberResponse update(@PathVariable UUID id, @Valid @RequestBody UpdateMemberRequest req) {
        return MemberResponse.of(team.updateMember(id, req.role(), req.status()));
    }

    @GetMapping("/invitations")
    @Operation(summary = "Convites pendentes")
    public List<InvitationResponse> invitations() {
        Instant now = clock.instant();
        return team.invitations().stream().map(i -> InvitationResponse.of(i, now)).toList();
    }

    @PostMapping("/invitations")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('TEAM_MANAGE')")
    @Operation(summary = "Convida alguém por e-mail (a pessoa define a própria senha ao aceitar)")
    public InvitationResponse invite(@Valid @RequestBody InviteRequest req) {
        TeamInvitation created = team.invite(new InviteCommand(Normalize.email(req.email()),
                Normalize.text(req.fullName()), req.role(), req.barberId()));
        return InvitationResponse.of(created, clock.instant());
    }

    @PostMapping("/invitations/{id}/resend")
    @PreAuthorize("hasAuthority('TEAM_MANAGE')")
    @Operation(summary = "Reenvia o convite com um novo link")
    public InvitationResponse resend(@PathVariable UUID id) {
        return InvitationResponse.of(team.resend(id), clock.instant());
    }

    @DeleteMapping("/invitations/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasAuthority('TEAM_MANAGE')")
    @Operation(summary = "Cancela um convite pendente")
    public void cancel(@PathVariable UUID id) {
        team.cancel(id);
    }

    public record UpdateMemberRequest(@NotNull(message = "Informe o perfil.") TenantRole role,
                                      @NotNull(message = "Informe a situação.") MembershipStatus status) {}

    public record InviteRequest(
            @NotBlank(message = "Informe o nome.") @Size(max = 120, message = "Use no máximo 120 caracteres.") String fullName,
            @NotBlank(message = "Informe o e-mail.") @Email(message = "E-mail inválido.") @Size(max = 254) String email,
            @NotNull(message = "Informe o perfil.") TenantRole role,
            UUID barberId) {}

    public record MemberResponse(UUID id, UUID userId, String fullName, String email,
                                 TenantRole role, MembershipStatus status, Instant createdAt) {
        static MemberResponse of(TenantUser tu) {
            return new MemberResponse(tu.getId(), tu.getUser().getId(), tu.getUser().getFullName(),
                    tu.getUser().getEmail(), tu.getRole(), tu.getStatus(), tu.getCreatedAt());
        }
    }

    public record InvitationResponse(UUID id, String fullName, String email, TenantRole role, UUID barberId,
                                     Instant expiresAt, boolean expired, Instant createdAt) {
        static InvitationResponse of(TeamInvitation i, Instant now) {
            return new InvitationResponse(i.getId(), i.getFullName(), i.getEmail(), i.getRole(), i.getBarberId(),
                    i.getExpiresAt(), i.isExpired(now), i.getCreatedAt());
        }
    }
}
