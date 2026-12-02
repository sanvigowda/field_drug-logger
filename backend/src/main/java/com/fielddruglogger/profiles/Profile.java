package com.fielddruglogger.profiles;

import java.time.Instant;
import java.util.UUID;

import tools.jackson.databind.JsonNode;

/**
 * One version of a test profile, exactly as stored. Nothing here is secret,
 * so the API returns it as is.
 *
 * profileHash is computed by the database (V2 trigger) from the definition.
 * The backend never computes or accepts it.
 */
public record Profile(
        String profileId,
        int version,
        String name,
        String target,
        ProfileMode mode,
        int phase,
        JsonNode definition,
        String profileHash,
        boolean enabled,
        boolean verified,
        Instant createdAt,
        UUID createdBy) {

    /**
     * True while the definition still holds textbook (not measured) values.
     * Also sent in the API's JSON as "placeholder", so the frontend can show
     * an UNVERIFIED warning without digging into the definition.
     */
    public boolean isPlaceholder() {
        return definition.path("placeholder").booleanValue(false);
    }
}
