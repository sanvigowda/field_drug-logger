package com.fielddruglogger;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import com.jayway.jsonpath.JsonPath;

/**
 * Helpers for tests that call the HTTP API: log in, create users, send
 * requests with a token. Rows can't be deleted, so every test makes fresh
 * names with {@link #uniqueName}.
 */
public abstract class ApiTestBase extends DatabaseTestBase {

    /** Password given to every user created with {@link #createUser}. */
    protected static final String PASSWORD = "operator-password-1";

    @Autowired
    protected MockMvc mvc;

    protected static String uniqueName(String prefix) {
        return prefix + UUID.randomUUID().toString().substring(0, 8);
    }

    protected ResultActions login(String username, String password) throws Exception {
        return mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"%s\",\"password\":\"%s\"}".formatted(username, password)));
    }

    protected String tokenFor(String username, String password) throws Exception {
        String body = login(username, password).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.token");
    }

    protected String adminToken() throws Exception {
        return tokenFor(ADMIN_USERNAME, ADMIN_PASSWORD);
    }

    /** Admin creates a user with {@link #PASSWORD}; returns its id. */
    protected String createUser(String username, String role) throws Exception {
        String body = postJson("/api/users", adminToken(), """
                {"username":"%s","fullName":"Test %s","password":"%s","role":"%s"}
                """.formatted(username, role, PASSWORD, role))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.id");
    }

    /** Creates a fresh OPERATOR and returns their token. */
    protected String operatorToken() throws Exception {
        String name = uniqueName("op");
        createUser(name, "OPERATOR");
        return tokenFor(name, PASSWORD);
    }

    protected ResultActions getWithToken(String url, String token) throws Exception {
        return mvc.perform(get(url).header("Authorization", "Bearer " + token));
    }

    protected ResultActions postJson(String url, String token, String json) throws Exception {
        return mvc.perform(post(url).header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).content(json));
    }

    protected ResultActions patchJson(String url, String token, String json) throws Exception {
        return mvc.perform(patch(url).header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).content(json));
    }
}
