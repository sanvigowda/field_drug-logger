package com.fielddruglogger.users;

import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.fielddruglogger.security.CurrentUser;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Account management. ADMIN only: SecurityConfig guards all of /api/users/**.
 * There is no DELETE endpoint: accounts are disabled, never removed.
 */
@RestController
@RequestMapping("/api/users")
public class UserController {

    private final UserService userService;

    public UserController(UserService userService) {
        this.userService = userService;
    }

    public record CreateUserRequest(
            @NotBlank String username,
            @NotBlank @Size(max = 200) String fullName,
            @Size(max = 50) String badgeNo,
            @NotBlank String password,
            @NotNull Role role) {
    }

    /** Every field optional: only the ones sent are changed. */
    public record UpdateUserRequest(
            @Size(min = 1, max = 200) String fullName,
            @Size(max = 50) String badgeNo,
            Role role,
            Boolean enabled,
            String password) {
    }

    @GetMapping
    public List<UserView> list() {
        return userService.list();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public UserView create(@Valid @RequestBody CreateUserRequest req) {
        return userService.create(req.username(), req.fullName(), req.badgeNo(),
                req.password(), req.role());
    }

    @PatchMapping("/{id}")
    public UserView update(@AuthenticationPrincipal CurrentUser me, @PathVariable UUID id,
                           @Valid @RequestBody UpdateUserRequest req) {
        return userService.adminUpdate(me.id(), id, req.fullName(), req.badgeNo(),
                req.role(), req.enabled(), req.password());
    }
}
