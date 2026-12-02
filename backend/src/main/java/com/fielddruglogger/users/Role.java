package com.fielddruglogger.users;

/**
 * The three roles (decision 9). The names match the CHECK constraint on
 * users.role, so they go to and from the database as plain text.
 */
public enum Role {
    /** Runs tests in the field. Sees only their own records (from Step 6). */
    OPERATOR,
    /** Reviews everyone's records, verifies the chain, makes corrections. */
    SUPERVISOR,
    /** Manages user accounts and test profiles. */
    ADMIN;

    /** The Spring Security authority name, e.g. "ROLE_ADMIN" for hasRole("ADMIN"). */
    public String authority() {
        return "ROLE_" + name();
    }
}
