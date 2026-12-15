package br.com.barberflow.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import br.com.barberflow.auth.security.Permission;
import br.com.barberflow.shared.error.ApiException;
import br.com.barberflow.tenant.SlugPolicy;
import br.com.barberflow.user.TenantRole;
import java.time.Duration;
import java.time.Instant;
import br.com.barberflow.user.User;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class PolicyUnitTest {

    @ParameterizedTest
    @ValueSource(strings = {"curta1", "semnumeros", "12345678", ""})
    void rejectsWeakPasswords(String password) {
        assertThatThrownBy(() -> PasswordPolicy.validate(password, "a@b.com"))
                .isInstanceOf(ApiException.class).hasMessageContaining("senha");
    }

    @Test
    void acceptsReasonablePassword() {
        assertThatCode(() -> PasswordPolicy.validate("Barbearia2026", "a@b.com")).doesNotThrowAnyException();
    }

    @Test
    void normalizesSlug() {
        assertThat(SlugPolicy.normalize("  Barbearia do Zé — Centro! ")).isEqualTo("barbearia-do-ze-centro");
    }

    @ParameterizedTest
    @ValueSource(strings = {"ab", "-abc", "abc-", "admin", "api", "com espaco", "UPPER"})
    void rejectsInvalidSlugs(String slug) {
        assertThat(SlugPolicy.isValid(slug)).isFalse();
    }

    @Test
    void permissionMatrix() {
        assertThat(Permission.forRole(TenantRole.OWNER)).containsExactlyInAnyOrder(Permission.values());
        assertThat(Permission.forRole(TenantRole.MANAGER))
                .contains(Permission.APPOINTMENTS_MANAGE, Permission.CUSTOMERS_MANAGE, Permission.TEAM_VIEW)
                .doesNotContain(Permission.TENANT_SETTINGS_MANAGE, Permission.NOTIFICATIONS_MANAGE, Permission.TEAM_MANAGE);
        assertThat(Permission.forRole(TenantRole.BARBER))
                .containsExactlyInAnyOrder(Permission.APPOINTMENTS_OWN);
        assertThat(Permission.forRole(null)).isEmpty();
    }

    @Test
    void ownerCanRevokeBarberManagementFromManagers() {
        assertThat(Permission.resolve(TenantRole.MANAGER, true, false)).contains(Permission.BARBERS_MANAGE);
        assertThat(Permission.resolve(TenantRole.MANAGER, false, false)).doesNotContain(Permission.BARBERS_MANAGE)
                .contains(Permission.APPOINTMENTS_MANAGE);
        assertThat(Permission.resolve(TenantRole.OWNER, false, false)).contains(Permission.BARBERS_MANAGE);
    }

    @Test
    void revenueIsHiddenFromManagersUnlessTheOwnerAllows() {
        assertThat(Permission.resolve(TenantRole.MANAGER, true, false))
                .contains(Permission.DASHBOARD_VIEW).doesNotContain(Permission.REVENUE_VIEW);
        assertThat(Permission.resolve(TenantRole.MANAGER, true, true)).contains(Permission.REVENUE_VIEW);
        assertThat(Permission.resolve(TenantRole.OWNER, false, false)).contains(Permission.REVENUE_VIEW);
        assertThat(Permission.resolve(TenantRole.BARBER, true, true))
                .doesNotContain(Permission.DASHBOARD_VIEW, Permission.REVENUE_VIEW);
    }

    @Test
    void accountLocksAfterThresholdAndUnlocksAfterDuration() {
        User user = new User("a@b.com", "hash", "A");
        Instant now = Instant.parse("2026-12-12T10:00:00Z");
        for (int i = 0; i < 3; i++) {
            user.registerFailedLogin(now, 3, Duration.ofMinutes(15));
        }
        assertThat(user.isLocked(now.plusSeconds(60))).isTrue();
        assertThat(user.isLocked(now.plus(Duration.ofMinutes(16)))).isFalse();
    }
}
