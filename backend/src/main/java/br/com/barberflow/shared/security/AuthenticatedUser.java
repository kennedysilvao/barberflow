package br.com.barberflow.shared.security;

import java.io.Serial;
import java.io.Serializable;
import java.security.Principal;
import java.util.UUID;

/**
 * Usuário autenticado, guardado na sessão do servidor.
 *
 * <p>{@link #getName()} é o ID do usuário: o Spring Session indexa as sessões por
 * esse nome, o que permite encerrar todas as sessões de um usuário (troca de
 * senha, bloqueio).
 *
 * <p>{@code tenantRole} é recarregado do banco a cada requisição pelo filtro de
 * validação de sessão; o valor gravado na sessão nunca é usado para autorizar.
 *
 * @param tenantId     barbearia ativa (nulo para SUPER_ADMIN sem barbearia)
 * @param membershipId vínculo em tenant_users correspondente ao tenant ativo
 * @param tenantRole   OWNER, MANAGER ou BARBER (nulo sem barbearia)
 */
public record AuthenticatedUser(
        UUID userId,
        String email,
        String fullName,
        boolean superAdmin,
        UUID tenantId,
        UUID membershipId,
        String tenantRole) implements Principal, Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Override
    public String getName() {
        return userId.toString();
    }

    public AuthenticatedUser withTenantRole(String role) {
        return new AuthenticatedUser(userId, email, fullName, superAdmin, tenantId, membershipId, role);
    }

    @Override
    public String toString() {
        // Evita expor e-mail/nome em logs acidentais.
        return "AuthenticatedUser[" + userId + "]";
    }
}
