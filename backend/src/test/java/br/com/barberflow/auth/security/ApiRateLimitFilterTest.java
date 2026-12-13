package br.com.barberflow.auth.security;

import static org.assertj.core.api.Assertions.assertThat;

import br.com.barberflow.shared.ratelimit.AttemptLimiter;
import br.com.barberflow.shared.security.AuthenticatedUser;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

class ApiRateLimitFilterTest {

    private final ApiRateLimitFilter filter =
            new ApiRateLimitFilter(new AttemptLimiter(), new ApiRateLimitProperties(3, Duration.ofMinutes(1)));

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void eachUserHasItsOwnBudgetAndExcessGets429() throws Exception {
        authenticate(UUID.randomUUID());
        for (int i = 0; i < 3; i++) {
            assertThat(call().getStatus()).isEqualTo(200);
        }
        MockHttpServletResponse limited = call();
        assertThat(limited.getStatus()).isEqualTo(429);
        assertThat(limited.getContentAsString()).contains("TOO_MANY_REQUESTS");
        assertThat(limited.getHeader("Retry-After")).isEqualTo("60");

        authenticate(UUID.randomUUID());
        assertThat(call().getStatus()).isEqualTo(200);
    }

    @Test
    void anonymousRequestsAreLeftToTheirOwnLimits() throws Exception {
        for (int i = 0; i < 10; i++) {
            assertThat(call().getStatus()).isEqualTo(200);
        }
    }

    private MockHttpServletResponse call() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(new MockHttpServletRequest("GET", "/api/customers"), response, new MockFilterChain());
        return response;
    }

    private static void authenticate(UUID userId) {
        AuthenticatedUser user = new AuthenticatedUser(userId, "u@teste.com", "Usuário", false, UUID.randomUUID(),
                UUID.randomUUID(), "OWNER");
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(user, null, List.of()));
    }
}
