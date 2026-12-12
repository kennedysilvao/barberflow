package br.com.barberflow.user;

import br.com.barberflow.shared.persistence.BaseEntity;
import br.com.barberflow.shared.persistence.GlobalEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Duration;
import java.time.Instant;

/**
 * Conta de acesso (global). O vínculo com barbearias e o perfil em cada uma
 * ficam em {@link TenantUser}, permitindo que um usuário pertença a várias.
 */
@Entity
@Table(name = "users")
@GlobalEntity("Conta global; o acesso a barbearias é controlado por tenant_users.")
public class User extends BaseEntity {

    @Column(nullable = false, length = 254)
    private String email;

    @Column(name = "password_hash", nullable = false)
    private String passwordHash;

    @Column(name = "full_name", nullable = false, length = 120)
    private String fullName;

    @Enumerated(EnumType.STRING)
    @Column(name = "platform_role", length = 20)
    private PlatformRole platformRole;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private UserStatus status = UserStatus.ACTIVE;

    @Column(name = "failed_login_count", nullable = false)
    private int failedLoginCount;

    @Column(name = "locked_until")
    private Instant lockedUntil;

    @Column(name = "last_login_at")
    private Instant lastLoginAt;

    @Column(name = "password_changed_at", nullable = false)
    private Instant passwordChangedAt;

    protected User() {}

    /** @param email já normalizado em minúsculas */
    public User(String email, String passwordHash, String fullName) {
        this.email = email;
        this.passwordHash = passwordHash;
        this.fullName = fullName;
        this.passwordChangedAt = Instant.now();
    }

    public static User superAdmin(String email, String passwordHash, String fullName) {
        User u = new User(email, passwordHash, fullName);
        u.platformRole = PlatformRole.SUPER_ADMIN;
        return u;
    }

    public boolean isLocked(Instant now) {
        return lockedUntil != null && lockedUntil.isAfter(now);
    }

    public boolean isActive() {
        return status == UserStatus.ACTIVE;
    }

    public boolean isSuperAdmin() {
        return platformRole == PlatformRole.SUPER_ADMIN;
    }

    public void registerFailedLogin(Instant now, int lockoutThreshold, Duration lockoutDuration) {
        failedLoginCount++;
        if (failedLoginCount >= lockoutThreshold) {
            lockedUntil = now.plus(lockoutDuration);
            failedLoginCount = 0;
        }
    }

    public void registerSuccessfulLogin(Instant now) {
        failedLoginCount = 0;
        lockedUntil = null;
        lastLoginAt = now;
    }

    public void changePassword(String newHash, Instant now) {
        this.passwordHash = newHash;
        this.passwordChangedAt = now;
        this.failedLoginCount = 0;
        this.lockedUntil = null;
    }

    public String getEmail() { return email; }
    public String getPasswordHash() { return passwordHash; }
    public String getFullName() { return fullName; }
    public PlatformRole getPlatformRole() { return platformRole; }
    public UserStatus getStatus() { return status; }
    public Instant getLastLoginAt() { return lastLoginAt; }
}
