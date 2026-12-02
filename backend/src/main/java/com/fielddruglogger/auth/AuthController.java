package com.fielddruglogger.auth;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.fielddruglogger.security.CurrentUser;
import com.fielddruglogger.security.TokenService;
import com.fielddruglogger.users.User;
import com.fielddruglogger.users.UserRepository;
import com.fielddruglogger.users.UserService;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;

/** Login, "who am I", and changing your own password. */
@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final UserRepository users;
    private final UserService userService;
    private final PasswordEncoder passwordEncoder;
    private final TokenService tokens;
    private final LoginThrottle throttle;
    /**
     * A real BCrypt hash of a random value. When the username doesn't exist we
     * still check the password against this, so the reply takes the same time
     * either way and can't reveal which usernames exist.
     */
    private final String dummyHash;

    public AuthController(UserRepository users, UserService userService,
                          PasswordEncoder passwordEncoder, TokenService tokens, LoginThrottle throttle) {
        this.users = users;
        this.userService = userService;
        this.passwordEncoder = passwordEncoder;
        this.tokens = tokens;
        this.throttle = throttle;
        this.dummyHash = passwordEncoder.encode(java.util.UUID.randomUUID().toString());
    }

    public record LoginRequest(@NotBlank String username, @NotBlank String password) {
    }

    public record LoginResponse(String token, String tokenType, Instant expiresAt, CurrentUser user) {
    }

    public record ErrorBody(String error) {
    }

    @PostMapping("/login")
    public ResponseEntity<?> login(@Valid @RequestBody LoginRequest req) {
        String username = UserService.normalizeUsername(req.username());

        Optional<Duration> blocked = throttle.blockedFor(username);
        if (blocked.isPresent()) {
            long seconds = Math.max(1, blocked.get().toSeconds());
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                    .header(HttpHeaders.RETRY_AFTER, Long.toString(seconds))
                    .body(new ErrorBody("Too many failed logins. Try again in " + seconds + " s."));
        }

        Optional<User> found = users.findByUsername(username);
        String hash = found.map(User::passwordHash).orElse(dummyHash);
        boolean passwordOk = passwordEncoder.matches(req.password(), hash);

        // One message for every failure (unknown user, wrong password, disabled),
        // so the reply never tells an attacker which part was wrong.
        if (found.isEmpty() || !passwordOk || !found.get().enabled()) {
            throttle.recordFailure(username);
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(new ErrorBody("Invalid username or password"));
        }

        throttle.recordSuccess(username);
        User user = found.get();
        TokenService.IssuedToken issued = tokens.issue(user);
        return ResponseEntity.ok(new LoginResponse(issued.token(), "Bearer", issued.expiresAt(),
                CurrentUser.of(user)));
    }

    /** Who the token belongs to, read fresh from the database. */
    @GetMapping("/me")
    public CurrentUser me(@AuthenticationPrincipal CurrentUser me) {
        return me;
    }

    public record ChangePasswordRequest(@NotBlank String currentPassword, @NotBlank String newPassword) {
    }

    @PostMapping("/password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void changePassword(@AuthenticationPrincipal CurrentUser me,
                               @Valid @RequestBody ChangePasswordRequest req) {
        userService.changeOwnPassword(me.id(), req.currentPassword(), req.newPassword());
    }
}
