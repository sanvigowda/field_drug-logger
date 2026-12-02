package com.fielddruglogger.profiles;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;

import com.fielddruglogger.ApiTestBase;
import com.jayway.jsonpath.JsonPath;

/**
 * Step 3 checks: listing, publishing versions, the definition check, and the
 * enabled / verified rules.
 *
 * Profiles can't be deleted, and Step 1's tests count the seeded ones, so
 * these tests never change a seeded profile: they publish fresh "TEST-..." IDs.
 */
class ProfileTests extends ApiTestBase {

    @Autowired
    private ProfileRepository repository;

    // ------------------------------------------------------------- helpers

    private static String newId() {
        return "TEST-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase(Locale.ROOT);
    }

    /** A valid COLOUR definition; purple is the positive colour. */
    private static String colourDefinition(String purple, boolean placeholder) {
        return """
                {"placeholder": %s,
                 "read_window_s": {"min": 5, "max": 60},
                 "outcomes": [
                   {"result": "POSITIVE", "class": "OPIATE", "label": "purple", "ref_hex": "%s"},
                   {"result": "NEGATIVE", "label": "no change", "ref_hex": "#F4F1E8"}],
                 "thresholds": {"max_dE": 15, "min_gap_dE": 5, "max_calibration_residual_dE": 6}}
                """.formatted(placeholder, purple);
    }

    private String publishBody(String definition) {
        return """
                {"name": "Test kit", "target": "Test drug", "mode": "COLOUR", "phase": 1,
                 "definition": %s}
                """.formatted(definition);
    }

    private String publish(String id, String body) throws Exception {
        return postJson("/api/profiles/" + id + "/versions", adminToken(), body)
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
    }

    private void setFlags(String id, int version, String json, int expectedStatus) throws Exception {
        patchJson("/api/profiles/" + id + "/versions/" + version, adminToken(), json)
                .andExpect(status().is(expectedStatus));
    }

    /** Which version of this profile operators get right now (null if none). */
    private Integer currentVersionFor(String id) throws Exception {
        String body = getWithToken("/api/profiles", operatorToken()).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        List<Integer> v = JsonPath.read(body, "$[?(@.profileId == '" + id + "')].version");
        return v.isEmpty() ? null : v.get(0);
    }

    // ------------------------------------------------------------- reading

    @Test
    void operatorsSeeOnlyEnabledProfilesIncludingAllOfPhase1() throws Exception {
        String body = getWithToken("/api/profiles", operatorToken()).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        List<String> ids = JsonPath.read(body, "$[*].profileId");
        assertThat(ids).contains("NDDK-CAN-FBB", "NDDK-OPI-MARQ", "NDDK-HER-MECKE",
                "NDDK-METH-SIMON", "NDDK-COC-COSCN", "UDS-MULTI");
        assertThat(ids).doesNotContain("KDK-KET", "NDDK-LSD-EHR");
        assertThat(ids).doesNotHaveDuplicates();                  // one version per profile
        List<Boolean> enabled = JsonPath.read(body, "$[*].enabled");
        assertThat(enabled).containsOnly(true);
    }

    @Test
    void allVersionsListIsForAdminsOnly() throws Exception {
        getWithToken("/api/profiles?all=true", operatorToken()).andExpect(status().isForbidden());

        String body = getWithToken("/api/profiles?all=true", adminToken()).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        List<String> ids = JsonPath.read(body, "$[*].profileId");
        assertThat(ids).contains("NDDK-LSD-EHR", "RAMAN-HANDHELD");
    }

    @Test
    void anExactVersionCanBeFetchedWithItsHash() throws Exception {
        getWithToken("/api/profiles/NDDK-OPI-MARQ/versions/1", operatorToken())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mode").value("COLOUR"))
                .andExpect(jsonPath("$.profileHash").value(org.hamcrest.Matchers.matchesPattern("^[0-9a-f]{64}$")))
                .andExpect(jsonPath("$.definition.outcomes[0].ref_hex").value("#6A1B9A"));

        getWithToken("/api/profiles/NDDK-OPI-MARQ/versions/99", operatorToken()).andExpect(status().isNotFound());
        getWithToken("/api/profiles/NO-SUCH-KIT/versions", operatorToken()).andExpect(status().isNotFound());
    }

    // ---------------------------------------------------------- publishing

    @Test
    void operatorsCantPublishOrSwitchFlags() throws Exception {
        String token = operatorToken();
        postJson("/api/profiles/" + newId() + "/versions", token, publishBody(colourDefinition("#6A1B9A", true)))
                .andExpect(status().isForbidden());
        patchJson("/api/profiles/NDDK-OPI-MARQ/versions/1", token, "{\"enabled\":false}")
                .andExpect(status().isForbidden());
    }

    @Test
    void aNewProfileStartsAsADisabledUnverifiedDraft() throws Exception {
        String id = newId();
        String body = publish(id.toLowerCase(Locale.ROOT), publishBody(colourDefinition("#6A1B9A", true)));

        assertThat((String) JsonPath.read(body, "$.profileId")).isEqualTo(id);   // ID is upper-cased
        assertThat((Integer) JsonPath.read(body, "$.version")).isEqualTo(1);
        assertThat((Boolean) JsonPath.read(body, "$.enabled")).isFalse();
        assertThat((Boolean) JsonPath.read(body, "$.verified")).isFalse();
        assertThat((String) JsonPath.read(body, "$.createdBy")).isNotNull();
        assertThat(currentVersionFor(id)).isNull();                // not usable until enabled
    }

    @Test
    void draftThenReleaseThenRollBack() throws Exception {
        String id = newId();
        publish(id, publishBody(colourDefinition("#6A1B9A", true)));
        setFlags(id, 1, "{\"enabled\":true}", 200);
        assertThat(currentVersionFor(id)).isEqualTo(1);

        // v2 only needs a definition: name, target, mode, phase carry over.
        String v2 = publish(id, "{\"definition\": " + colourDefinition("#5A2B8A", true) + "}");
        assertThat((Integer) JsonPath.read(v2, "$.version")).isEqualTo(2);
        assertThat((String) JsonPath.read(v2, "$.name")).isEqualTo("Test kit");
        assertThat(currentVersionFor(id)).isEqualTo(1);           // still a draft

        setFlags(id, 2, "{\"enabled\":true}", 200);                // release
        assertThat(currentVersionFor(id)).isEqualTo(2);
        assertThat(repository.find(id, 1).orElseThrow().enabled()).isFalse();

        setFlags(id, 1, "{\"enabled\":true}", 200);                // roll back
        assertThat(currentVersionFor(id)).isEqualTo(1);

        setFlags(id, 1, "{\"enabled\":false}", 200);               // switch the kit off
        assertThat(currentVersionFor(id)).isNull();
    }

    @Test
    void sameDefinitionGivesTheSameHashWhateverTheKeyOrder() throws Exception {
        String a = publish(newId(), publishBody("""
                {"read_window_s": {"min": 5, "max": 60}, "placeholder": true,
                 "outcomes": [{"result": "POSITIVE", "class": "X", "label": "red", "ref_hex": "#AA0000"},
                              {"result": "NEGATIVE", "label": "none", "ref_hex": "#FFFFFF"}],
                 "thresholds": {"max_dE": 15, "min_gap_dE": 5, "max_calibration_residual_dE": 6}}"""));
        String b = publish(newId(), publishBody("""
                {"thresholds": {"max_calibration_residual_dE": 6, "min_gap_dE": 5, "max_dE": 15},
                 "outcomes": [{"ref_hex": "#AA0000", "label": "red", "class": "X", "result": "POSITIVE"},
                              {"ref_hex": "#FFFFFF", "label": "none", "result": "NEGATIVE"}],
                 "placeholder": true, "read_window_s": {"max": 60, "min": 5}}"""));
        String c = publish(newId(), publishBody(colourDefinition("#AA0001", true)));

        String hashA = JsonPath.read(a, "$.profileHash");
        assertThat((String) JsonPath.read(b, "$.profileHash")).isEqualTo(hashA);
        assertThat((String) JsonPath.read(c, "$.profileHash")).isNotEqualTo(hashA);
    }

    @Test
    void modeCantChangeAndNewProfilesNeedAllFields() throws Exception {
        String id = newId();
        publish(id, publishBody(colourDefinition("#6A1B9A", true)));

        postJson("/api/profiles/" + id + "/versions", adminToken(),
                "{\"mode\": \"STRIP\", \"definition\": " + colourDefinition("#6A1B9A", true) + "}")
                .andExpect(status().isBadRequest());
        postJson("/api/profiles/" + newId() + "/versions", adminToken(),
                "{\"definition\": " + colourDefinition("#6A1B9A", true) + "}")
                .andExpect(status().isBadRequest());
        postJson("/api/profiles/bad_id!/versions", adminToken(), publishBody(colourDefinition("#6A1B9A", true)))
                .andExpect(status().isBadRequest());
    }

    // ------------------------------------------------- definition checking

    @Test
    void brokenDefinitionsAreRejectedWithTheReason() throws Exception {
        String good = colourDefinition("#6A1B9A", true);
        Map<String, String> broken = Map.of(
                "exactly one NEGATIVE", good.replace("\"NEGATIVE\"", "\"POSITIVE\", \"class\": \"Y\""),
                "ref_hex", good.replace("#6A1B9A", "purple"),
                "read_window_s", good.replace("\"max\": 60", "\"max\": 2"),
                "thresholds.max_dE", good.replace("\"max_dE\": 15, ", ""),
                "must be POSITIVE or NEGATIVE", good.replace("\"NEGATIVE\"", "\"INCONCLUSIVE\""));

        for (var e : broken.entrySet()) {
            String body = postJson("/api/profiles/" + newId() + "/versions", adminToken(), publishBody(e.getValue()))
                    .andExpect(status().isBadRequest())
                    .andReturn().getResponse().getContentAsString();
            assertThat(body).as("reason for: " + e.getKey()).contains(e.getKey());
        }
    }

    @Test
    void seedDefinitionsPassTheCheckExceptTheTwoIncompleteDeferredOnes() {
        List<String> failing = repository.findAll().stream()
                .filter(p -> p.version() == 1 && !p.profileId().startsWith("TEST-"))
                .filter(p -> !ProfileDefinitionValidator.problems(p.mode(), p.definition()).isEmpty())
                .map(Profile::profileId)
                .toList();
        assertThat(failing).containsExactlyInAnyOrder("NDDK-LSD-EHR", "PCDK-AA-HYDROX");
    }

    @Test
    void anIncompleteProfileCantBeEnabled() throws Exception {
        setFlags("NDDK-LSD-EHR", 1, "{\"enabled\":true}", 409);
        assertThat(repository.find("NDDK-LSD-EHR", 1).orElseThrow().enabled()).isFalse();
    }

    // ------------------------------------------------------------ verified

    @Test
    void placeholderColoursCantBeMarkedVerifiedButMeasuredOnesCan() throws Exception {
        String id = newId();
        publish(id, publishBody(colourDefinition("#6A1B9A", true)));
        setFlags(id, 1, "{\"verified\":true}", 409);

        publish(id, "{\"definition\": " + colourDefinition("#5E1F8C", false) + "}");
        setFlags(id, 2, "{\"verified\":true, \"enabled\":true}", 200);
        Profile v2 = repository.find(id, 2).orElseThrow();
        assertThat(v2.verified()).isTrue();
        assertThat(v2.enabled()).isTrue();
    }

    // ------------------------------------------------------------ database

    @Test
    void databaseAllowsOnlyOneEnabledVersionPerProfile() throws Exception {
        String id = newId();
        publish(id, publishBody(colourDefinition("#6A1B9A", true)));
        publish(id, "{\"definition\": " + colourDefinition("#5A2B8A", true) + "}");
        setFlags(id, 1, "{\"enabled\":true}", 200);

        // Bypass the backend: even the owner can't enable a second version.
        assertThatThrownBy(() -> ownerJdbc().update(
                "UPDATE test_profiles SET enabled = true WHERE profile_id = ? AND version = 2", id))
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("test_profiles_one_enabled_version");
    }
}
