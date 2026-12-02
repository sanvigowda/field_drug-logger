package com.fielddruglogger.users;

import java.time.Instant;
import java.util.UUID;

/**
 * One row of the users table, exactly as stored.
 *
 * This object holds the password hash, so it never leaves the backend:
 * controllers return {@link UserView} instead.
 */
public record User(
        UUID id,
        String username,
        String fullName,
        String badgeNo,
        String passwordHash,
        Role role,
        boolean enabled,
        Instant createdAt) {
}
