package com.fielddruglogger.security;

import java.nio.charset.StandardCharsets;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.security.web.SecurityFilterChain;

/**
 * Who may call what.
 *
 * Every request passes through Spring Security's filter chain first:
 *   1. read "Authorization: Bearer <token>"
 *   2. check the token's HS256 signature, issuer and expiry   (JwtDecoder)
 *   3. load the user from the database, reject if disabled    (CurrentUserConverter)
 *   4. check the role against the rules below
 * No token or a bad token gets 401; a valid token with the wrong role gets 403.
 */
@Configuration
public class SecurityConfig {

    /** HS256 needs a key of at least 256 bits = 32 bytes. */
    private static final int MIN_SECRET_BYTES = 32;

    private final SecretKey jwtKey;

    public SecurityConfig(@Value("${app.security.jwt-secret}") String secret) {
        byte[] bytes = secret.getBytes(StandardCharsets.UTF_8);
        if (bytes.length < MIN_SECRET_BYTES || secret.startsWith("change-me")) {
            throw new IllegalStateException("JWT_SECRET in .env is missing, a placeholder, or shorter "
                    + "than " + MIN_SECRET_BYTES + " characters. Generate one with: "
                    + "python -c \"import secrets; print(secrets.token_urlsafe(48))\"");
        }
        this.jwtKey = new SecretKeySpec(bytes, "HmacSHA256");
    }

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http,
                                            CurrentUserConverter currentUserConverter) throws Exception {
        http
                // CSRF attacks ride on cookies the browser sends automatically.
                // We use no cookies (the token goes in a header the frontend
                // adds itself), so CSRF protection has nothing to protect.
                .csrf(csrf -> csrf.disable())
                // Stateless: the server keeps no login sessions; the token is the proof.
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(HttpMethod.GET, "/api/health", "/actuator/health").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/auth/login").permitAll()
                        // Public keys are public: anyone may check signatures.
                        .requestMatchers(HttpMethod.GET, "/api/keys").permitAll()
                        // Verifying the chain: supervisors and admins.
                        .requestMatchers("/api/records/verify", "/api/records/*/verify")
                                .hasAnyRole("SUPERVISOR", "ADMIN")
                        .requestMatchers("/api/admin/**").hasRole("ADMIN")
                        .requestMatchers("/api/users/**").hasRole("ADMIN")
                        // Profiles: everyone logged in may read; only admins change them.
                        .requestMatchers(HttpMethod.POST, "/api/profiles/**").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.PATCH, "/api/profiles/**").hasRole("ADMIN")
                        // Spring's internal error page, so error replies aren't turned into 401s.
                        .requestMatchers("/error").permitAll()
                        // Everything else: any logged-in, enabled user.
                        .anyRequest().authenticated())
                .oauth2ResourceServer(rs -> rs.jwt(jwt -> jwt.jwtAuthenticationConverter(currentUserConverter)));
        return http.build();
    }

    @Bean
    JwtEncoder jwtEncoder() {
        return NimbusJwtEncoder.withSecretKey(jwtKey).algorithm(MacAlgorithm.HS256).build();
    }

    @Bean
    JwtDecoder jwtDecoder() {
        // Accept ONLY HS256 tokens signed with our key. Tokens claiming another
        // algorithm (including "none", i.e. unsigned) are rejected.
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withSecretKey(jwtKey)
                .macAlgorithm(MacAlgorithm.HS256).build();
        // Default checks (exp / nbf, with 60 s clock skew) plus our issuer.
        decoder.setJwtValidator(JwtValidators.createDefaultWithIssuer(TokenService.ISSUER));
        return decoder;
    }

    /**
     * BCrypt with a configurable cost. Each +1 doubles the work: 12 is about
     * 0.25 s per hash on a laptop, slow enough to make guessing expensive.
     * Tests use 4 to stay fast.
     */
    @Bean
    PasswordEncoder passwordEncoder(@Value("${app.security.bcrypt-strength}") int strength) {
        return new BCryptPasswordEncoder(strength);
    }
}
