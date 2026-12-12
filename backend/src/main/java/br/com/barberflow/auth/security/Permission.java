package br.com.barberflow.auth.security;

import static br.com.barberflow.user.TenantRole.BARBER;
import static br.com.barberflow.user.TenantRole.MANAGER;
import static br.com.barberflow.user.TenantRole.OWNER;

import br.com.barberflow.user.TenantRole;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Matriz de permissões (RBAC). Os perfis são fixos no MVP, por isso a matriz vive
 * no código (versionada e testada) e não em tabelas editáveis.
 * Cada permissão vira uma authority usada em {@code @PreAuthorize}.
 */
public enum Permission {

    TENANT_SETTINGS_MANAGE(OWNER),
    TEAM_VIEW(OWNER, MANAGER),
    TEAM_MANAGE(OWNER),
    BARBERS_MANAGE(OWNER, MANAGER),
    SERVICES_MANAGE(OWNER),
    APPOINTMENTS_MANAGE(OWNER, MANAGER),
    APPOINTMENTS_OWN(OWNER, MANAGER, BARBER),
    CUSTOMERS_MANAGE(OWNER, MANAGER),
    CUSTOMERS_VIEW(OWNER, MANAGER, BARBER),
    DASHBOARD_VIEW(OWNER, MANAGER),
    WHATSAPP_MANAGE(OWNER);

    private final Set<TenantRole> roles;

    Permission(TenantRole... roles) {
        this.roles = EnumSet.copyOf(Arrays.asList(roles));
    }

    /**
     * Permissões efetivas do perfil considerando as opções da barbearia
     * (ex.: o proprietário pode retirar do gerente a gestão de barbeiros).
     */
    public static Set<Permission> resolve(TenantRole role, boolean managerCanManageBarbers) {
        Set<Permission> permissions = forRole(role);
        if (role == MANAGER && !managerCanManageBarbers) {
            permissions.remove(BARBERS_MANAGE);
        }
        return permissions;
    }

    /** Permissões padrão do perfil, sem as opções da barbearia. */
    public static Set<Permission> forRole(TenantRole role) {
        if (role == null) {
            return EnumSet.noneOf(Permission.class);
        }
        return Arrays.stream(values()).filter(p -> p.roles.contains(role))
                .collect(Collectors.toCollection(() -> EnumSet.noneOf(Permission.class)));
    }
}
