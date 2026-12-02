package com.fielddruglogger.users;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/**
 * Account rules: password policy, creating users, admin edits, and a user
 * changing their own password.
 */
@Service
public class UserService {

    /** Same pattern as the CHECK constraint in V1, checked here for a clear error. */
    private static final String USERNAME_PATTERN = "^[a-z0-9._-]{3,40}$";
    static final int MIN_PASSWORD_LENGTH = 12;
    /** BCrypt only reads the first 72 BYTES of a password and ignores the rest. */
    static final int MAX_PASSWORD_BYTES = 72;

    private final UserRepository users;
    private final PasswordEncoder passwordEncoder;

    public UserService(UserRepository users, PasswordEncoder passwordEncoder) {
        this.users = users;
        this.passwordEncoder = passwordEncoder;
    }

    /** Usernames are stored lowercase, so "Sanvi" and "sanvi" are the same login. */
    public static String normalizeUsername(String username) {
        return username == null ? "" : username.trim().toLowerCase(Locale.ROOT);
    }

    /**
     * Rejects passwords that are too short, or too long for BCrypt. A 100-byte
     * password would be silently cut to 72 bytes, so it's refused instead.
     */
    public static void checkPasswordPolicy(String password) {
        if (password == null || password.length() < MIN_PASSWORD_LENGTH) {
            throw badRequest("Password must be at least " + MIN_PASSWORD_LENGTH + " characters");
        }
        if (password.getBytes(StandardCharsets.UTF_8).length > MAX_PASSWORD_BYTES) {
            throw badRequest("Password must be at most " + MAX_PASSWORD_BYTES + " bytes");
        }
    }

    public List<UserView> list() {
        return users.findAll().stream().map(UserView::of).toList();
    }

    public UserView create(String username, String fullName, String badgeNo,
                           String password, Role role) {
        String name = normalizeUsername(username);
        if (!name.matches(USERNAME_PATTERN)) {
            throw badRequest("Username must be 3-40 characters: a-z, 0-9, dot, dash, underscore");
        }
        checkPasswordPolicy(password);
        try {
            User created = users.insert(name, fullName.trim(), blankToNull(badgeNo),
                    passwordEncoder.encode(password), role);
            return UserView.of(created);
        } catch (DuplicateKeyException e) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Username or badge number is already in use");
        }
    }

    /**
     * An admin edits another account. Fields left null are not changed.
     *
     * An admin can't take away their own admin access (demote or disable
     * themselves). Every change is made by an enabled admin to someone else,
     * so this alone means there's always at least one enabled admin left.
     */
    public UserView adminUpdate(UUID actingAdminId, UUID targetId, String fullName,
                                String badgeNo, Role role, Boolean enabled, String newPassword) {
        User u = users.findById(targetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such user"));

        boolean self = u.id().equals(actingAdminId);
        if (self && ((role != null && role != Role.ADMIN) || Boolean.FALSE.equals(enabled))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "You can't remove your own admin access. Ask another admin.");
        }

        String hash = u.passwordHash();
        if (newPassword != null) {
            checkPasswordPolicy(newPassword);
            hash = passwordEncoder.encode(newPassword);
        }
        try {
            User updated = users.update(u.id(),
                    fullName != null ? fullName.trim() : u.fullName(),
                    badgeNo != null ? blankToNull(badgeNo) : u.badgeNo(),
                    hash,
                    role != null ? role : u.role(),
                    enabled != null ? enabled : u.enabled());
            return UserView.of(updated);
        } catch (DuplicateKeyException e) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Badge number is already in use");
        }
    }

    /**
     * Any user changes their own password, proving they know the current one.
     * This matters for operator identity: after the first login, not even the
     * admin who created the account knows the password.
     */
    public void changeOwnPassword(UUID userId, String currentPassword, String newPassword) {
        User u = users.findById(userId).orElseThrow();
        if (currentPassword == null || !passwordEncoder.matches(currentPassword, u.passwordHash())) {
            throw badRequest("Current password is wrong");
        }
        checkPasswordPolicy(newPassword);
        users.update(u.id(), u.fullName(), u.badgeNo(), passwordEncoder.encode(newPassword),
                u.role(), u.enabled());
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private static ResponseStatusException badRequest(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}
