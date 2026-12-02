package com.fielddruglogger.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.UUID;

import javax.crypto.spec.SecretKeySpec;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import com.fielddruglogger.DatabaseTestBase;
import com.fielddruglogger.security.TokenService;
import com.jayway.jsonpath.JsonPath;

/**
 * Step 2 checks, over real HTTP requests (MockMvc) against the real database.
 *
 * Users can't be deleted, so every test creates its own fresh usernames.
 */
class AuthAndUsersTests extends DatabaseTestBase {

    private static final String PASSWORD = "operator-password-1";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate appJdbc;

    // ------------------------------------------------------------- helpers

    private static String uniqueName(String prefix) {
        return prefix + UUID.randomUUID().toString().substring(0, 8);
    }

    private ResultActions login(String username, String password) throws Exception {
        return mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"%s\",\"password\":\"%s\"}".formatted(username, password)));
    }

    private String tokenFor(String username, String password) throws Exception {
        String body = login(username, password).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.token");
    }

    private String adminToken() throws Exception {
        return tokenFor(ADMIN_USERNAME, ADMIN_PASSWORD);
    }

    /** Admin creates a user; returns its id. */
    private String createUser(String username, String role) throws Exception {
        String body = mvc.perform(post("/api/users").header("Authorization", "Bearer " + adminToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username":"%s","fullName":"Test %s","password":"%s","role":"%s"}
                                """.formatted(username, role, PASSWORD, role)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.id");
    }

    private ResultActions adminPatch(String userId, String json) throws Exception {
        return mvc.perform(patch("/api/users/" + userId).header("Authorization", "Bearer " + adminToken())
                .contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private ResultActions getWithToken(String url, String token) throws Exception {
        return mvc.perform(get(url).header("Authorization", "Bearer " + token));
    }

    /** Builds a token like the real one, but with a chosen key and times. */
    private static String craftToken(String secret, String subject, Instant issued, Instant expires) {
        var encoder = NimbusJwtEncoder.withSecretKey(
                new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256")).build();
        var claims = JwtClaimsSet.builder().issuer(TokenService.ISSUER).subject(subject)
                .issuedAt(issued).expiresAt(expires).build();
        return encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
                .getTokenValue();
    }

    private static String b64url(String s) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(s.getBytes(StandardCharsets.UTF_8));
    }

    private static String fromB64url(String s) {
        return new String(Base64.getUrlDecoder().decode(s), StandardCharsets.UTF_8);
    }

    // ------------------------------------------------------- public routes

    @Test
    void healthStaysPublic() throws Exception {
        mvc.perform(get("/api/health")).andExpect(status().isOk());
        mvc.perform(get("/actuator/health")).andExpect(status().isOk());
    }

    // ------------------------------------------------------ first admin

    @Test
    void firstAdminIsCreatedFromEnvWithABcryptHash() throws Exception {
        String token = adminToken();
        getWithToken("/api/auth/me", token)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value(ADMIN_USERNAME))
                .andExpect(jsonPath("$.role").value("ADMIN"));

        String hash = appJdbc.queryForObject(
                "SELECT password_hash FROM users WHERE username = ?", String.class, ADMIN_USERNAME);
        assertThat(hash).startsWith("$2a$").doesNotContain(ADMIN_PASSWORD);
    }

    // ------------------------------------------------------------- login

    @Test
    void loginReturnsTokenAndUser() throws Exception {
        String name = uniqueName("op");
        createUser(name, "OPERATOR");

        login(name.toUpperCase(), PASSWORD)            // usernames are case-insensitive
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.token").isString())
                .andExpect(jsonPath("$.expiresAt").isString())
                .andExpect(jsonPath("$.user.username").value(name))
                .andExpect(jsonPath("$.user.role").value("OPERATOR"))
                .andExpect(jsonPath("$.user.passwordHash").doesNotExist());
    }

    @Test
    void wrongPasswordAndUnknownUserGetTheSameAnswer() throws Exception {
        String name = uniqueName("op");
        createUser(name, "OPERATOR");

        String wrongPassword = login(name, "not-the-password").andExpect(status().isUnauthorized())
                .andReturn().getResponse().getContentAsString();
        String unknownUser = login(uniqueName("ghost"), "not-the-password").andExpect(status().isUnauthorized())
                .andReturn().getResponse().getContentAsString();
        assertThat(unknownUser).isEqualTo(wrongPassword);
    }

    @Test
    void sixthAttemptAfterFiveFailuresIsBlockedEvenWithTheRightPassword() throws Exception {
        String name = uniqueName("op");
        createUser(name, "OPERATOR");

        for (int i = 0; i < LoginThrottle.MAX_FAILURES; i++) {
            login(name, "wrong-guess-" + i).andExpect(status().isUnauthorized());
        }
        login(name, PASSWORD)
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"));
    }

    // ----------------------------------------------------- bad tokens: 401

    @Test
    void noTokenGets401() throws Exception {
        mvc.perform(get("/api/auth/me")).andExpect(status().isUnauthorized());
    }

    @Test
    void garbageTokenGets401() throws Exception {
        getWithToken("/api/auth/me", "not.a.token").andExpect(status().isUnauthorized());
    }

    @Test
    void editedTokenGets401() throws Exception {
        String name = uniqueName("op");
        createUser(name, "OPERATOR");
        String[] parts = tokenFor(name, PASSWORD).split("\\.");

        // Change the payload (role OPERATOR -> ADMIN) but keep the old signature.
        String payload = fromB64url(parts[1]).replace("\"OPERATOR\"", "\"ADMIN\"");
        String forged = parts[0] + "." + b64url(payload) + "." + parts[2];

        getWithToken("/api/auth/me", forged).andExpect(status().isUnauthorized());
    }

    @Test
    void unsignedAlgNoneTokenGets401() throws Exception {
        String name = uniqueName("op");
        String id = createUser(name, "OPERATOR");
        String header = b64url("{\"alg\":\"none\"}");
        String payload = b64url("{\"iss\":\"%s\",\"sub\":\"%s\",\"exp\":%d}"
                .formatted(TokenService.ISSUER, id, Instant.now().plusSeconds(3600).getEpochSecond()));

        getWithToken("/api/auth/me", header + "." + payload + ".").andExpect(status().isUnauthorized());
    }

    @Test
    void tokenSignedWithAnotherSecretGets401() throws Exception {
        String id = createUser(uniqueName("op"), "OPERATOR");
        String token = craftToken("some-other-secret-that-is-also-32-bytes-long", id,
                Instant.now(), Instant.now().plusSeconds(3600));

        getWithToken("/api/auth/me", token).andExpect(status().isUnauthorized());
    }

    @Test
    void expiredTokenGets401() throws Exception {
        String id = createUser(uniqueName("op"), "OPERATOR");
        // Expired 10 minutes ago (beyond the 60 s allowance for clock differences).
        String token = craftToken(JWT_SECRET, id,
                Instant.now().minusSeconds(9 * 3600), Instant.now().minusSeconds(600));

        getWithToken("/api/auth/me", token).andExpect(status().isUnauthorized());
    }

    // ---------------------------------------------------------- roles: 403

    @Test
    void operatorAndSupervisorCantManageUsers() throws Exception {
        for (String role : new String[] {"OPERATOR", "SUPERVISOR"}) {
            String name = uniqueName("u");
            createUser(name, role);
            getWithToken("/api/users", tokenFor(name, PASSWORD)).andExpect(status().isForbidden());
        }
    }

    @Test
    void adminListsUsersWithoutPasswordHashes() throws Exception {
        getWithToken("/api/users", adminToken())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].username").isString())
                .andExpect(jsonPath("$[0].passwordHash").doesNotExist());
    }

    // ------------------------------------------- changes apply immediately

    @Test
    void disablingAUserLocksOutTheirExistingToken() throws Exception {
        String name = uniqueName("op");
        String id = createUser(name, "OPERATOR");
        String token = tokenFor(name, PASSWORD);
        getWithToken("/api/auth/me", token).andExpect(status().isOk());

        adminPatch(id, "{\"enabled\":false}").andExpect(status().isOk());

        getWithToken("/api/auth/me", token).andExpect(status().isUnauthorized());
        login(name, PASSWORD).andExpect(status().isUnauthorized());
    }

    @Test
    void roleChangeAppliesToAnExistingToken() throws Exception {
        String name = uniqueName("op");
        String id = createUser(name, "OPERATOR");
        String token = tokenFor(name, PASSWORD);   // the token still says OPERATOR...
        getWithToken("/api/users", token).andExpect(status().isForbidden());

        adminPatch(id, "{\"role\":\"ADMIN\"}").andExpect(status().isOk());

        // ...but the role comes from the database, so the same token now works.
        getWithToken("/api/users", token).andExpect(status().isOk());
    }

    // ------------------------------------------------------ account rules

    @Test
    void duplicateUsernameGets409() throws Exception {
        String name = uniqueName("op");
        createUser(name, "OPERATOR");
        mvc.perform(post("/api/users").header("Authorization", "Bearer " + adminToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username":"%s","fullName":"Copy","password":"%s","role":"OPERATOR"}
                                """.formatted(name, PASSWORD)))
                .andExpect(status().isConflict());
    }

    @Test
    void weakOrTooLongPasswordsAreRejected() throws Exception {
        for (String bad : new String[] {"short", "x".repeat(73)}) {
            mvc.perform(post("/api/users").header("Authorization", "Bearer " + adminToken())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"username":"%s","fullName":"Weak","password":"%s","role":"OPERATOR"}
                                    """.formatted(uniqueName("op"), bad)))
                    .andExpect(status().isBadRequest());
        }
    }

    @Test
    void adminCantRemoveTheirOwnAdminAccess() throws Exception {
        String adminId = JsonPath.read(getWithToken("/api/auth/me", adminToken())
                .andReturn().getResponse().getContentAsString(), "$.id");

        adminPatch(adminId, "{\"enabled\":false}").andExpect(status().isConflict());
        adminPatch(adminId, "{\"role\":\"OPERATOR\"}").andExpect(status().isConflict());
        getWithToken("/api/users", adminToken()).andExpect(status().isOk());
    }

    @Test
    void userChangesOwnPassword() throws Exception {
        String name = uniqueName("op");
        createUser(name, "OPERATOR");
        String token = tokenFor(name, PASSWORD);
        String newPassword = "my-own-secret-pass";

        mvc.perform(post("/api/auth/password").header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPassword\":\"wrong-current-pw\",\"newPassword\":\"%s\"}"
                                .formatted(newPassword)))
                .andExpect(status().isBadRequest());

        mvc.perform(post("/api/auth/password").header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPassword\":\"%s\",\"newPassword\":\"%s\"}"
                                .formatted(PASSWORD, newPassword)))
                .andExpect(status().isNoContent());

        login(name, PASSWORD).andExpect(status().isUnauthorized());
        login(name, newPassword).andExpect(status().isOk());
    }
}
