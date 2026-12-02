package com.fielddruglogger.security;

import java.util.List;
import java.util.UUID;

import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;
import org.springframework.stereotype.Component;

import com.fielddruglogger.users.User;
import com.fielddruglogger.users.UserRepository;

/**
 * Runs on every request AFTER the token's signature, issuer and expiry have
 * been checked. It turns the token into the logged-in user.
 *
 * It looks the user up in the database each time (one indexed query), so:
 *  - disabling an account locks the officer out immediately, even with a
 *    token that hasn't expired yet;
 *  - a role change applies immediately, because the role comes from the
 *    database, not from the "role" claim inside the token.
 */
@Component
public class CurrentUserConverter implements Converter<Jwt, AbstractAuthenticationToken> {

    private final UserRepository users;

    public CurrentUserConverter(UserRepository users) {
        this.users = users;
    }

    @Override
    public AbstractAuthenticationToken convert(Jwt jwt) {
        UUID id;
        try {
            id = UUID.fromString(jwt.getSubject());
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new InvalidBearerTokenException("Token has no valid subject");
        }
        User user = users.findById(id)
                .filter(User::enabled)
                .orElseThrow(() -> new InvalidBearerTokenException("Account is disabled or unknown"));

        var authorities = List.of(new SimpleGrantedAuthority(user.role().authority()));
        return new UsernamePasswordAuthenticationToken(CurrentUser.of(user), null, authorities);
    }
}
