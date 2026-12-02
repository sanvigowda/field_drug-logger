package com.fielddruglogger.users;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

/**
 * Creates the first ADMIN from .env, once (decision 14).
 *
 * Runs on every startup but only acts when the users table is EMPTY. After
 * that, the admin creates every other account through the API, and
 * ADMIN_PASSWORD in .env is no longer read (changing it does nothing).
 *
 * No default credentials exist anywhere in Git: if there are no users and no
 * real password is configured, the backend refuses to start.
 */
@Component
public class AdminBootstrap implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(AdminBootstrap.class);

    private final UserRepository users;
    private final UserService userService;
    private final String username;
    private final String password;

    public AdminBootstrap(UserRepository users, UserService userService,
                          @Value("${app.bootstrap.admin-username}") String username,
                          @Value("${app.bootstrap.admin-password}") String password) {
        this.users = users;
        this.userService = userService;
        this.username = username;
        this.password = password;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (users.count() > 0) {
            return;
        }
        if (password.isBlank() || password.startsWith("change-me")) {
            throw new IllegalStateException("The users table is empty, so the first admin must be "
                    + "created, but ADMIN_PASSWORD in .env is missing or still the placeholder. "
                    + "Set a real password (12+ characters) and start again.");
        }
        try {
            userService.create(username, "Administrator", null, password, Role.ADMIN);
        } catch (ResponseStatusException e) {
            throw new IllegalStateException("Can't create the first admin from .env: " + e.getReason(), e);
        }
        log.info("Created the first ADMIN account '{}' from .env", UserService.normalizeUsername(username));
    }
}
