package com.fielddruglogger.users;

import java.time.Instant;
import java.util.UUID;

/** What the API shows about a user. Everything except the password hash. */
public record UserView(
        UUID id,
        String username,
        String fullName,
        String badgeNo,
        Role role,
        boolean enabled,
        Instant createdAt) {

    public static UserView of(User u) {
        return new UserView(u.id(), u.username(), u.fullName(), u.badgeNo(),
                u.role(), u.enabled(), u.createdAt());
    }
}
