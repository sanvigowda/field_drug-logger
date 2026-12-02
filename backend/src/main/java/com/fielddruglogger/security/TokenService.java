package com.fielddruglogger.security;

import java.time.Duration;
import java.time.Instant;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;

import com.fielddruglogger.users.User;

/**
 * Issues the JWT a user gets after logging in.
 *
 * The token's payload is only base64, so ANYONE can read it: it holds
 * identity, never secrets. What stops it being edited is the HS256
 * signature made with JWT_SECRET.
 */
@Service
public class TokenService {

    /** Written into every token and checked on every request ("iss" claim). */
    public static final String ISSUER = "field-drug-logger";

    private final JwtEncoder encoder;
    private final Duration lifetime;

    public TokenService(JwtEncoder encoder,
                        @Value("${app.security.token-lifetime}") Duration lifetime) {
        this.encoder = encoder;
        this.lifetime = lifetime;
    }

    public record IssuedToken(String token, Instant expiresAt) {
    }

    public IssuedToken issue(User user) {
        Instant now = Instant.now();
        Instant expires = now.plus(lifetime);
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(ISSUER)
                .subject(user.id().toString())       // who: the user's UUID
                .issuedAt(now)
                .expiresAt(expires)                  // one shift (8 h by default)
                // For the frontend to display. The server does NOT trust these:
                // it re-reads the role from the database on every request.
                .claim("username", user.username())
                .claim("role", user.role().name())
                .build();
        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
        String token = encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
        return new IssuedToken(token, expires);
    }
}
