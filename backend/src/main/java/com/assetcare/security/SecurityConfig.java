package com.assetcare.security;

import com.assetcare.auth.SessionRepository;
import com.assetcare.common.AppProperties;
import com.assetcare.user.UserStatus;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;
import org.springframework.security.oauth2.server.resource.web.DefaultBearerTokenResolver;
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.header.writers.ContentSecurityPolicyHeaderWriter;
import org.springframework.security.web.header.writers.DelegatingRequestMatcherHeaderWriter;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter.ReferrerPolicy;
import org.springframework.security.web.util.matcher.NegatedRequestMatcher;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.OrRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

@Configuration
class SecurityConfig {
    /** Everything not listed here needs a signed-in user. */
    private static RequestMatcher publicRoutes() {
        var paths = PathPatternRequestMatcher.withDefaults();
        var posts = Arrays.stream(new String[] {
                "register", "resend-verification", "verify-email", "login",
                "refresh", "forgot-password", "reset-password" })
                .map(name -> (RequestMatcher) paths.matcher(HttpMethod.POST, "/api/v1/auth/" + name));
        var reports = java.util.stream.Stream.of((RequestMatcher) paths.matcher(HttpMethod.POST, "/api/v1/public/passports/{token}/report"));
        var reads = Arrays.stream(new String[] {
                "/api/v1/health", "/actuator/**", "/api/v1/public/**", "/api/docs", "/api/docs-json", "/api/docs-json/**", "/api/swagger-ui/**" })
                .map(path -> (RequestMatcher) paths.matcher(HttpMethod.GET, path));
        return new OrRequestMatcher(java.util.stream.Stream.of(posts, reads, reports).flatMap(s -> s).toList());
    }

    @Bean
    SecurityFilterChain filterChain(HttpSecurity http, JwtDecoder decoder, SessionRepository sessions,
            ApiKeyAuthentication apiKeys) throws Exception {
        var open = publicRoutes();
        var resolver = new DefaultBearerTokenResolver();
        return http
                // No cookie authenticates a request except refresh, which also needs a custom header.
                .csrf(csrf -> csrf.disable())
                .cors(cors -> {})
                .headers(headers -> headers
                        .referrerPolicy(r -> r.policy(ReferrerPolicy.NO_REFERRER))
                        // The API serves data only; the docs page is the one thing that needs scripts.
                        .addHeaderWriter(new DelegatingRequestMatcherHeaderWriter(
                                new NegatedRequestMatcher(PathPatternRequestMatcher.withDefaults().matcher("/api/swagger-ui/**")),
                                new ContentSecurityPolicyHeaderWriter("default-src 'none'; frame-ancestors 'none'"))))
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(requests -> requests
                        .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                        .requestMatchers(open).permitAll()
                        .anyRequest().authenticated())
                .oauth2ResourceServer(oauth -> oauth
                        // A stale token must not block sign-in or refresh.
                        .bearerTokenResolver(request -> open.matches(request) || isApiKey(request) ? null : resolver.resolve(request))
                        .jwt(jwt -> jwt.decoder(decoder).jwtAuthenticationConverter(token -> {
                            // Checked per request so that revoking a session takes effect immediately.
                            var user = sessions.findActiveUser(
                                            UUID.fromString(token.getClaimAsString("sid")),
                                            UUID.fromString(token.getSubject()), UserStatus.ACTIVE)
                                    .orElseThrow(() -> new InvalidBearerTokenException("Session ended"));
                            return UsernamePasswordAuthenticationToken.authenticated(user, token, List.of());
                        })))
                .addFilterBefore(apiKeyFilter(apiKeys), BearerTokenAuthenticationFilter.class)
                .build();
    }

    private static boolean isApiKey(HttpServletRequest request) {
        var header = request.getHeader("Authorization");
        return header != null && header.startsWith("Bearer " + ApiKeyAuthentication.PREFIX);
    }

    /** A key that is unknown, expired or not allowed here leaves the request signed out. */
    private static OncePerRequestFilter apiKeyFilter(ApiKeyAuthentication apiKeys) {
        return new OncePerRequestFilter() {
            @Override
            protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                    FilterChain chain) throws ServletException, IOException {
                if (isApiKey(request)) {
                    apiKeys.authenticate(request.getHeader("Authorization").substring(7), request.getMethod(),
                                    request.getRequestURI())
                            .ifPresent(user -> {
                                var context = SecurityContextHolder.createEmptyContext();
                                context.setAuthentication(
                                        UsernamePasswordAuthenticationToken.authenticated(user, null, List.of()));
                                SecurityContextHolder.setContext(context);
                            });
                }
                chain.doFilter(request, response);
            }
        };
    }

    private static SecretKey key(AppProperties properties) {
        return new SecretKeySpec(properties.jwtSecret().getBytes(StandardCharsets.UTF_8), "HmacSHA256");
    }

    @Bean
    JwtEncoder jwtEncoder(AppProperties properties) {
        return new NimbusJwtEncoder(new ImmutableSecret<>(key(properties)));
    }

    @Bean
    JwtDecoder jwtDecoder(AppProperties properties) {
        return NimbusJwtDecoder.withSecretKey(key(properties)).macAlgorithm(MacAlgorithm.HS256).build();
    }

    @Bean
    PasswordEncoder passwordEncoder() {
        return Argon2PasswordEncoder.defaultsForSpringSecurity_v5_8();
    }

    @Bean
    CorsConfigurationSource corsConfigurationSource(AppProperties properties) {
        var cors = new CorsConfiguration();
        cors.setAllowedOrigins(List.of(properties.webOrigin()));
        cors.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE"));
        cors.setAllowedHeaders(List.of("Authorization", "Content-Type", "X-Client", "Idempotency-Key"));
        cors.setAllowCredentials(true);
        var source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", cors);
        return source;
    }
}
