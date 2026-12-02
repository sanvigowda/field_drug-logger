package com.fielddruglogger.security;

import java.util.UUID;

import com.fielddruglogger.users.Role;
import com.fielddruglogger.users.User;

/**
 * The logged-in user for the current request, loaded fresh from the database.
 *
 * Controllers get it with {@code @AuthenticationPrincipal CurrentUser me}.
 * From Step 6, a test record's operator_id is {@code me.id()}, never a value
 * sent by the browser (decision 5).
 */
public record CurrentUser(UUID id, String username, String fullName, Role role) {

    public static CurrentUser of(User u) {
        return new CurrentUser(u.id(), u.username(), u.fullName(), u.role());
    }
}
