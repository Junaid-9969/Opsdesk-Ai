package com.opsdesk.security;

import com.opsdesk.config.OpsDeskProperties;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.DelegatingPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.session.ChangeSessionIdAuthenticationStrategy;
import org.springframework.security.web.authentication.session.CompositeSessionAuthenticationStrategy;
import org.springframework.security.web.authentication.session.SessionAuthenticationStrategy;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextHolderFilter;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfAuthenticationStrategy;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.security.web.header.writers.DelegatingRequestMatcherHeaderWriter;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter;
import org.springframework.security.web.header.writers.StaticHeadersWriter;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.AnyRequestMatcher;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

/**
 * Web security: cookie-based session authentication, CSRF protection, exact-origin CORS, security headers and
 * default-deny request authorization. Fine-grained rules are enforced per endpoint with
 * {@code @PreAuthorize("hasAuthority('...')")} and again in the services (resource-level checks).
 *
 * <p>Authentication itself is a JSON endpoint (see AuthController): the browser never sees a token, only the
 * HttpOnly session cookie, which is why every unsafe request must also carry the CSRF header.
 */
@Configuration
@EnableMethodSecurity
public class SecurityConfig {

    private static final String API = "/api/v1";

    @Bean
    public PasswordEncoder passwordEncoder(OpsDeskProperties properties) {
        // The {bcrypt} prefix in stored hashes lets a future algorithm be introduced without invalidating old hashes.
        return new DelegatingPasswordEncoder("bcrypt",
                Map.of("bcrypt", new BCryptPasswordEncoder(properties.security().bcryptStrength())));
    }

    @Bean
    public AuthenticationManager authenticationManager(AppUserDetailsService userDetailsService, PasswordEncoder encoder) {
        DaoAuthenticationProvider provider = new DaoAuthenticationProvider(userDetailsService);
        provider.setPasswordEncoder(encoder);
        // The account status is checked after the password, in AuthService, so that disabled accounts cannot be
        // told apart from wrong passwords by timing or by message.
        provider.setPreAuthenticationChecks(user -> { });
        return new ProviderManager(provider);
    }

    @Bean
    public SecurityContextRepository securityContextRepository() {
        return new HttpSessionSecurityContextRepository();
    }

    @Bean
    public CsrfTokenRepository csrfTokenRepository(
            @Value("${server.servlet.session.cookie.secure:true}") boolean secure,
            @Value("${server.servlet.session.cookie.same-site:lax}") String sameSite) {
        CookieCsrfTokenRepository repository = CookieCsrfTokenRepository.withHttpOnlyFalse(); // Angular must read it
        repository.setCookiePath("/");
        repository.setCookieCustomizer(cookie -> {
            cookie.sameSite(sameSite);
            if (secure) {
                cookie.secure(true);
            }
        });
        return repository;
    }

    /** Applied after a successful login: new session id (no session fixation) and a new CSRF token. */
    @Bean
    public SessionAuthenticationStrategy sessionAuthenticationStrategy(CsrfTokenRepository csrfTokenRepository) {
        return new CompositeSessionAuthenticationStrategy(List.of(
                new ChangeSessionIdAuthenticationStrategy(),
                new CsrfAuthenticationStrategy(csrfTokenRepository)));
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource(OpsDeskProperties properties) {
        List<String> origins = properties.security().corsAllowedOrigins();
        for (String origin : origins) {
            if (origin.contains("*")) {
                throw new IllegalStateException(
                        "opsdesk.security.cors-allowed-origins must list exact origins; wildcards are not allowed "
                                + "together with credentials. Offending value: " + origin);
            }
        }
        CorsConfiguration configuration = new CorsConfiguration();
        configuration.setAllowedOrigins(origins);                     // empty list = same-origin only
        configuration.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        configuration.setAllowedHeaders(List.of("Content-Type", "Accept", "X-XSRF-TOKEN", "X-Requested-With",
                "X-Correlation-Id", "Idempotency-Key"));
        configuration.setExposedHeaders(List.of("X-Correlation-Id", "Retry-After", "Content-Disposition", "Idempotency-Replayed"));
        configuration.setAllowCredentials(true);
        configuration.setMaxAge(3600L);
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration(API + "/**", configuration);
        return source;
    }

    @Bean
    public SecurityFilterChain securityFilterChain(
            HttpSecurity http,
            CorsConfigurationSource corsConfigurationSource,
            CsrfTokenRepository csrfTokenRepository,
            SecurityContextRepository securityContextRepository,
            AuthenticatedUserLoader userLoader,
            SecurityErrorWriter errorWriter,
            OpsDeskProperties properties) throws Exception {

        PathPatternRequestMatcher.Builder paths = PathPatternRequestMatcher.withDefaults();

        http
                .cors(cors -> cors.configurationSource(corsConfigurationSource))
                .csrf(csrf -> csrf
                        .csrfTokenRepository(csrfTokenRepository)
                        .csrfTokenRequestHandler(new SpaCsrfTokenRequestHandler()))
                .securityContext(context -> context.securityContextRepository(securityContextRepository))
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.IF_REQUIRED))
                .formLogin(form -> form.disable())
                .httpBasic(basic -> basic.disable())
                .logout(logout -> logout.disable())
                .requestCache(cache -> cache.disable())
                .exceptionHandling(exceptions -> exceptions
                        .authenticationEntryPoint(errorWriter::unauthenticated)
                        .accessDeniedHandler(errorWriter::accessDenied))
                .headers(headers -> {
                    headers.frameOptions(frame -> frame.deny());
                    headers.contentTypeOptions(Customizer.withDefaults());
                    headers.referrerPolicy(referrer -> referrer.policy(ReferrerPolicyHeaderWriter.ReferrerPolicy.NO_REFERRER));
                    headers.httpStrictTransportSecurity(hsts -> {
                        if (properties.security().hstsEnabled()) {
                            // Spring only writes this header on requests it considers secure, but behind a
                            // TLS-terminating proxy the backend usually sees plain http (docs/deployment.md). When
                            // HSTS is switched on it is therefore always written; browsers ignore it on a plain-http
                            // response, as the specification requires, so this cannot lock anybody out.
                            hsts.includeSubDomains(true).maxAgeInSeconds(31_536_000)
                                    .requestMatcher(AnyRequestMatcher.INSTANCE);
                        } else {
                            hsts.disable();
                        }
                    });
                    headers.addHeaderWriter(new StaticHeadersWriter("Permissions-Policy",
                            "camera=(), microphone=(), geolocation=(), payment=()"));
                    // API responses are JSON and are never meant to be rendered, framed or scripted.
                    headers.addHeaderWriter(new DelegatingRequestMatcherHeaderWriter(
                            paths.matcher(API + "/**"),
                            new StaticHeadersWriter("Content-Security-Policy",
                                    "default-src 'none'; frame-ancestors 'none'; base-uri 'none'")));
                })
                .authorizeHttpRequests(authorize -> authorize
                        .requestMatchers(HttpMethod.POST, API + "/auth/login").permitAll()
                        .requestMatchers(HttpMethod.GET, API + "/auth/csrf", API + "/meta/config").permitAll()
                        .requestMatchers(HttpMethod.GET, "/actuator/health", "/actuator/health/**", "/actuator/info").permitAll()
                        .requestMatchers("/actuator/**").hasAuthority(Permission.SETTINGS_MANAGE.authority())
                        // The OpenAPI document and Swagger UI only exist in the dev profile; elsewhere these paths 404.
                        .requestMatchers("/v3/api-docs", "/v3/api-docs/**", "/swagger-ui.html", "/swagger-ui/**").permitAll()
                        .requestMatchers("/error").permitAll()
                        .requestMatchers(API + "/**").authenticated()
                        .anyRequest().denyAll())
                .addFilterAfter(new UserRefreshFilter(userLoader, errorWriter), SecurityContextHolderFilter.class);

        return http.build();
    }
}
