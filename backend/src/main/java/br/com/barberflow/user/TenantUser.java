package br.com.barberflow.user;

import br.com.barberflow.shared.persistence.TenantScopedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.util.UUID;

/** Vínculo de um usuário com uma barbearia, com o perfil (papel) nela. */
@Entity
@Table(name = "tenant_users")
public class TenantUser extends TenantScopedEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false, updatable = false)
    private User user;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private TenantRole role;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private MembershipStatus status = MembershipStatus.ACTIVE;

    protected TenantUser() {}

    /** Cria vínculo em contexto de sistema (ex.: cadastro de nova barbearia). */
    public TenantUser(UUID tenantId, User user, TenantRole role) {
        super(tenantId);
        this.user = user;
        this.role = role;
    }

    public void changeRole(TenantRole role) {
        this.role = role;
    }

    public void changeStatus(MembershipStatus status) {
        this.status = status;
    }

    public boolean isActive() {
        return status == MembershipStatus.ACTIVE;
    }

    public User getUser() { return user; }
    public TenantRole getRole() { return role; }
    public MembershipStatus getStatus() { return status; }
}
