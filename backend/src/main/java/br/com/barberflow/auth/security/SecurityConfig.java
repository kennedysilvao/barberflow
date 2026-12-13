package br.com.barberflow.auth.security;

import br.com.barberflow.shared.ratelimit.AttemptLimiter;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.DelegatingPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.AuthorizationFilter;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter;

/**
 * Segurança da API.
 *
 * <ul>
 *   <li>Sessão no servidor (Spring Session JDBC); o cookie BF_SESSION é HttpOnly,
 *       SameSite=Lax e Secure em produção. Nenhum token fica acessível ao JavaScript.</li>
 *   <li>CSRF por double-submit: cookie XSRF-TOKEN (legível pelo frontend) que deve
 *       ser reenviado no header X-XSRF-TOKEN em toda requisição que altera estado.</li>
 *   <li>Autorização por perfil/permissão via {@code @PreAuthorize}.</li>
 * </ul>
 */
@Configuration
@EnableMethodSecurity
public class SecurityConfig {

    public static final String[] PUBLIC_ENDPOINTS = {
            "/api/auth/csrf",
            "/api/auth/login",
            "/api/auth/register",
            "/api/auth/password/forgot",
            "/api/auth/password/reset",
            "/api/auth/invitations/preview",
            "/api/auth/invitations/accept",
            "/api/public/**",
            "/api/webhooks/**",
            "/actuator/health", "/actuator/health/**",
            "/api/docs/**", "/swagger-ui/**", "/swagger-ui.html"
    };

    @Bean
    SecurityFilterChain apiSecurity(HttpSecurity http, SessionStateLoader sessionStateLoader,
                                    CookieCsrfTokenRepository csrfTokenRepository, AttemptLimiter limiter,
                                    ApiRateLimitProperties rateLimit) throws Exception {
        // Carrega o token CSRF em toda requisição, garantindo que o cookie exista.
        CsrfTokenRequestAttributeHandler csrfHandler = new CsrfTokenRequestAttributeHandler();
        csrfHandler.setCsrfRequestAttributeName(null);

        http
            .csrf(csrf -> csrf
                    // Webhooks são chamados pela Meta (sem cookie); a proteção é a assinatura HMAC.
                    .ignoringRequestMatchers("/api/webhooks/**")
                    .csrfTokenRepository(csrfTokenRepository)
                    .csrfTokenRequestHandler(csrfHandler))
            .cors(AbstractHttpConfigurer::disable)
            .httpBasic(AbstractHttpConfigurer::disable)
            .formLogin(AbstractHttpConfigurer::disable)
            .requestCache(AbstractHttpConfigurer::disable)
            .securityContext(ctx -> ctx.securityContextRepository(securityContextRepository()))
            .logout(logout -> logout
                    .logoutUrl("/api/auth/logout")
                    .deleteCookies("BF_SESSION")
                    .logoutSuccessHandler((req, res, auth) -> res.setStatus(204)))
            .exceptionHandling(ex -> ex
                    .authenticationEntryPoint(JsonSecurityHandlers.entryPoint())
                    .accessDeniedHandler(JsonSecurityHandlers.accessDenied()))
            .headers(headers -> headers
                    .referrerPolicy(r -> r.policy(ReferrerPolicyHeaderWriter.ReferrerPolicy.STRICT_ORIGIN_WHEN_CROSS_ORIGIN))
                    .contentSecurityPolicy(csp -> csp.policyDirectives("frame-ancestors 'none'")))
            .authorizeHttpRequests(auth -> auth
                    .requestMatchers(HttpMethod.OPTIONS, "/**").denyAll()
                    .requestMatchers(PUBLIC_ENDPOINTS).permitAll()
                    .requestMatchers("/api/admin/**").hasRole("SUPER_ADMIN")
                    .requestMatchers("/api/**").authenticated()
                    .anyRequest().denyAll())
            .addFilterBefore(new SessionValidationFilter(sessionStateLoader), AuthorizationFilter.class)
            // Mesma posição, depois da validação da sessão (a ordem de inclusão é mantida).
            .addFilterBefore(new ApiRateLimitFilter(limiter, rateLimit), AuthorizationFilter.class);
        return http.build();
    }

    @Bean
    HttpSessionSecurityContextRepository securityContextRepository() {
        return new HttpSessionSecurityContextRepository();
    }

    /**
     * O cookie XSRF-TOKEN segue a regra do cookie de sessão: Secure em produção. Sem
     * isso, atrás do proxy (que fala HTTP com o backend) ele sairia sem Secure.
     */
    @Bean
    CookieCsrfTokenRepository csrfTokenRepository(
            @Value("${server.servlet.session.cookie.secure:true}") boolean secureCookie) {
        CookieCsrfTokenRepository repository = CookieCsrfTokenRepository.withHttpOnlyFalse();
        repository.setCookieCustomizer(cookie -> cookie.sameSite("Lax").path("/").secure(secureCookie));
        return repository;
    }

    /** Argon2id como padrão; o prefixo {id} permite migrar de algoritmo no futuro. */
    @Bean
    PasswordEncoder passwordEncoder() {
        String defaultId = "argon2";
        return new DelegatingPasswordEncoder(defaultId, Map.of(
                defaultId, Argon2PasswordEncoder.defaultsForSpringSecurity_v5_8(),
                "bcrypt", new BCryptPasswordEncoder()));
    }
}
