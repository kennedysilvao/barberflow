package br.com.barberflow.team;

import br.com.barberflow.shared.persistence.TenantScopedEntity;
import br.com.barberflow.user.TenantRole;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/**
 * Convite para alguém entrar na equipe. A conta só é criada no aceite, quando a
 * própria pessoa define a senha; ninguém escolhe senha por outra pessoa.
 * Guarda apenas o hash do token enviado por e-mail.
 */
@Entity
@Table(name = "team_invitations")
public class TeamInvitation extends TenantScopedEntity {

    @Column(nullable = false, length = 254, updatable = false)
    private String email;

    @Column(name = "full_name", nullable = false, length = 120)
    private String fullName;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private TenantRole role;

    @Column(name = "barber_id")
    private UUID barberId;

    @Column(name = "token_hash", nullable = false)
    private byte[] tokenHash;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "accepted_at")
    private Instant acceptedAt;

    @Column(name = "invited_by")
    private UUID invitedBy;

    protected TeamInvitation() {}

    public TeamInvitation(String email, String fullName, TenantRole role, UUID barberId, byte[] tokenHash,
                          Instant expiresAt, UUID invitedBy) {
        this.email = email;
        this.fullName = fullName;
        this.role = role;
        this.barberId = barberId;
        this.tokenHash = tokenHash;
        this.expiresAt = expiresAt;
        this.invitedBy = invitedBy;
    }

    /** Novo token e nova validade (reenvio); o link anterior deixa de funcionar. */
    public void renew(byte[] tokenHash, Instant expiresAt) {
        this.tokenHash = tokenHash;
        this.expiresAt = expiresAt;
    }

    public boolean isUsable(Instant now) {
        return acceptedAt == null && expiresAt.isAfter(now);
    }

    public boolean isExpired(Instant now) {
        return !expiresAt.isAfter(now);
    }

    public void markAccepted(Instant now) {
        this.acceptedAt = now;
    }

    public String getEmail() { return email; }
    public String getFullName() { return fullName; }
    public TenantRole getRole() { return role; }
    public UUID getBarberId() { return barberId; }
    public Instant getExpiresAt() { return expiresAt; }
    public Instant getAcceptedAt() { return acceptedAt; }
}
