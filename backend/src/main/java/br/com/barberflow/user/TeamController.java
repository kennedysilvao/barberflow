package br.com.barberflow.user;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Equipe (usuários vinculados) da barbearia atual. Cadastro/edição chegam na Fase 2. */
@RestController
@RequestMapping("/api/team")
@Tag(name = "Equipe")
@PreAuthorize("hasAuthority('TEAM_VIEW')")
public class TeamController {

    private final TeamService team;

    public TeamController(TeamService team) {
        this.team = team;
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

    public record MemberResponse(UUID id, UUID userId, String fullName, String email,
                                 TenantRole role, MembershipStatus status, Instant createdAt) {
        static MemberResponse of(TenantUser tu) {
            return new MemberResponse(tu.getId(), tu.getUser().getId(), tu.getUser().getFullName(),
                    tu.getUser().getEmail(), tu.getRole(), tu.getStatus(), tu.getCreatedAt());
        }
    }
}
