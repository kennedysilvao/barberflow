package br.com.barberflow.shared.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import jakarta.servlet.ServletRequest;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class TrustedProxyFilterTest {

    private static final String SECRET = "s".repeat(40);

    @Test
    void withoutSecretNothingChanges() throws Exception {
        MockHttpServletRequest request = request("/api/auth/login");
        request.addHeader(TrustedProxyFilter.CLIENT_IP_HEADER, "203.0.113.9");

        Result result = run(new TrustedProxyFilter(""), request);

        assertThat(result.response.getStatus()).isEqualTo(200);
        assertThat(result.remoteAddr).isEqualTo("10.0.0.1");
    }

    @Test
    void requestsWithoutTheSecretAreRejectedAsNotFound() throws Exception {
        TrustedProxyFilter filter = new TrustedProxyFilter(SECRET);

        assertThat(run(filter, request("/api/auth/login")).response.getStatus()).isEqualTo(404);

        MockHttpServletRequest wrong = request("/api/auth/login");
        wrong.addHeader(TrustedProxyFilter.SECRET_HEADER, "x".repeat(40));
        Result result = run(filter, wrong);
        assertThat(result.response.getStatus()).isEqualTo(404);
        assertThat(result.remoteAddr).isNull();
    }

    @Test
    void healthCheckStaysOpenForTheHostingPlatform() throws Exception {
        Result result = run(new TrustedProxyFilter(SECRET), request("/actuator/health"));
        assertThat(result.response.getStatus()).isEqualTo(200);
        assertThat(result.remoteAddr).isEqualTo("10.0.0.1");
    }

    @Test
    void trustedProxyProvidesTheRealClientIp() throws Exception {
        MockHttpServletRequest request = request("/api/public/barbershops/x");
        request.addHeader(TrustedProxyFilter.SECRET_HEADER, SECRET);
        request.addHeader(TrustedProxyFilter.CLIENT_IP_HEADER, " 2001:db8::7 ");

        Result result = run(new TrustedProxyFilter(SECRET), request);

        assertThat(result.response.getStatus()).isEqualTo(200);
        assertThat(result.remoteAddr).isEqualTo("2001:db8::7");
    }

    @Test
    void invalidClientIpIsIgnored() throws Exception {
        MockHttpServletRequest request = request("/api/auth/login");
        request.addHeader(TrustedProxyFilter.SECRET_HEADER, SECRET);
        request.addHeader(TrustedProxyFilter.CLIENT_IP_HEADER, "1.2.3.4, 5.6.7.8");

        assertThat(run(new TrustedProxyFilter(SECRET), request).remoteAddr).isEqualTo("10.0.0.1");
    }

    @Test
    void shortSecretStopsTheStartup() {
        assertThatThrownBy(() -> new TrustedProxyFilter("curto")).hasMessageContaining("APP_PROXY_SECRET")
                .hasMessageNotContaining("curto");
    }

    private static MockHttpServletRequest request(String path) {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", path);
        request.setRemoteAddr("10.0.0.1");
        return request;
    }

    private static Result run(TrustedProxyFilter filter, MockHttpServletRequest request) throws Exception {
        AtomicReference<String> seen = new AtomicReference<>();
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(request, response, new MockFilterChain() {
            @Override
            public void doFilter(ServletRequest req, jakarta.servlet.ServletResponse res) {
                seen.set(req.getRemoteAddr());
            }
        });
        return new Result(response, seen.get());
    }

    private record Result(MockHttpServletResponse response, String remoteAddr) {}
}
