package com.fielddruglogger.profiles;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import tools.jackson.databind.JsonNode;

/**
 * Checks a profile definition before it can be published or enabled.
 *
 * The database accepts any JSON, but the CV service (Step 5) classifies
 * photos with exactly this JSON. A missing threshold or a bad colour would
 * crash it, or worse, produce a wrong result. Catching that here gives the
 * admin a clear list of problems instead.
 *
 * Returns ALL problems found, not just the first, so they can be fixed in one go.
 */
public final class ProfileDefinitionValidator {

    /** Generous upper bound; real definitions are about 1 KB. */
    static final int MAX_DEFINITION_CHARS = 64_000;

    private static final Set<String> STRIP_RESULTS = Set.of("POSITIVE", "NEGATIVE", "INVALID", "INCONCLUSIVE");

    private ProfileDefinitionValidator() {
    }

    public static List<String> problems(ProfileMode mode, JsonNode def) {
        List<String> p = new ArrayList<>();
        if (def == null || !def.isObject()) {
            p.add("definition must be a JSON object");
            return p;
        }
        if (def.toString().length() > MAX_DEFINITION_CHARS) {
            p.add("definition is larger than " + MAX_DEFINITION_CHARS + " characters");
        }
        if (def.has("placeholder") && !def.get("placeholder").isBoolean()) {
            p.add("placeholder must be true or false");
        }
        switch (mode) {
            case COLOUR -> checkColour(def, p);
            case STRIP -> checkStrip(def, p);
            case INSTRUMENT -> checkInstrument(def, p);
        }
        return p;
    }

    // ------------------------------------------------------------- COLOUR

    private static void checkColour(JsonNode def, List<String> p) {
        checkReadWindow(def, p);

        JsonNode outcomes = def.path("outcomes");
        if (!outcomes.isArray() || outcomes.size() < 2) {
            p.add("outcomes must list at least 2 reference colours");
        } else {
            int positives = 0;
            int negatives = 0;
            int i = 0;
            for (JsonNode o : outcomes.values()) {
                String where = "outcomes[" + i++ + "]";
                String result = o.path("result").asString("");
                if (result.equals("POSITIVE")) {
                    positives++;
                    if (isBlankString(o.path("class"))) {
                        p.add(where + ": a POSITIVE outcome needs a class (e.g. \"OPIATE\")");
                    }
                } else if (result.equals("NEGATIVE")) {
                    negatives++;
                } else {
                    // INCONCLUSIVE is never a reference colour: it's what the
                    // rules return when no colour matches well enough.
                    p.add(where + ": result must be POSITIVE or NEGATIVE");
                }
                if (!o.path("ref_hex").asString("").matches("^#[0-9A-Fa-f]{6}$")) {
                    p.add(where + ": ref_hex must be a colour like \"#6A1B9A\"");
                }
                if (isBlankString(o.path("label"))) {
                    p.add(where + ": label must describe the colour (e.g. \"purple / violet\")");
                }
            }
            if (negatives != 1) {
                p.add("outcomes must have exactly one NEGATIVE (found " + negatives + ")");
            }
            if (positives < 1) {
                p.add("outcomes must have at least one POSITIVE");
            }
        }

        JsonNode t = def.path("thresholds");
        for (String key : List.of("max_dE", "min_gap_dE", "max_calibration_residual_dE")) {
            JsonNode v = t.path(key);
            if (!v.isNumber() || v.doubleValue() <= 0) {
                p.add("thresholds." + key + " must be a number above 0");
            }
        }
    }

    // -------------------------------------------------------------- STRIP

    private static void checkStrip(JsonNode def, List<String> p) {
        checkReadWindow(def, p);

        JsonNode panels = def.path("panels");
        if (!panels.isArray() || panels.isEmpty()) {
            p.add("panels must list at least one drug panel (e.g. [\"THC\", \"MOR\"])");
        } else {
            Set<String> seen = new HashSet<>();
            for (JsonNode panel : panels.values()) {
                if (isBlankString(panel) || !seen.add(panel.asString())) {
                    p.add("panels must be distinct, non-empty names");
                    break;
                }
            }
        }

        JsonNode rules = def.path("rules");
        for (String key : List.of("no_control_line", "control_and_test", "control_only")) {
            if (!STRIP_RESULTS.contains(rules.path(key).asString(""))) {
                p.add("rules." + key + " must be one of " + STRIP_RESULTS);
            }
        }
        JsonNode faint = rules.path("faint_test_ratio");
        double min = faint.path("min").doubleValue(-1);
        double max = faint.path("max").doubleValue(-1);
        if (!faint.path("min").isNumber() || !faint.path("max").isNumber()
                || min < 0 || max > 1 || min >= max) {
            p.add("rules.faint_test_ratio needs numbers 0 <= min < max <= 1");
        }
        if (!STRIP_RESULTS.contains(faint.path("result").asString(""))) {
            p.add("rules.faint_test_ratio.result must be one of " + STRIP_RESULTS);
        }
    }

    // --------------------------------------------------------- INSTRUMENT

    private static void checkInstrument(JsonNode def, List<String> p) {
        JsonNode fields = def.path("fields");
        if (!fields.isArray() || fields.isEmpty()) {
            p.add("fields must list what the operator types in (e.g. [\"panel\", \"result\"])");
        } else {
            for (JsonNode f : fields.values()) {
                if (isBlankString(f)) {
                    p.add("fields must be non-empty names");
                    break;
                }
            }
        }
    }

    // ------------------------------------------------------------- shared

    /** The timer in the app (Step 7) and the TIMING rule (Step 5) use this. */
    private static void checkReadWindow(JsonNode def, List<String> p) {
        JsonNode w = def.path("read_window_s");
        JsonNode min = w.path("min");
        JsonNode max = w.path("max");
        if (!min.isIntegralNumber() || !max.isIntegralNumber()
                || min.intValue() < 0 || max.intValue() <= min.intValue()) {
            p.add("read_window_s needs whole seconds with 0 <= min < max (from the kit leaflet)");
        }
    }

    private static boolean isBlankString(JsonNode n) {
        return !n.isString() || n.asString().isBlank();
    }
}
