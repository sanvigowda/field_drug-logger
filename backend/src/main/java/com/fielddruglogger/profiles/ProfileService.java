package com.fielddruglogger.profiles;

import java.util.List;
import java.util.Locale;
import java.util.UUID;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import tools.jackson.databind.JsonNode;

/**
 * Profile rules: publish a new version (checked first), and switch the
 * enabled / verified flags. A definition is never edited (decision 10).
 */
@Service
public class ProfileService {

    /** Same characters as the CHECK in V2, plus a sensible length. */
    private static final String PROFILE_ID_PATTERN = "^[A-Z0-9-]{2,40}$";

    private final ProfileRepository profiles;

    public ProfileService(ProfileRepository profiles) {
        this.profiles = profiles;
    }

    public static String normalizeId(String profileId) {
        return profileId == null ? "" : profileId.trim().toUpperCase(Locale.ROOT);
    }

    public List<Profile> listEnabled() {
        return profiles.findEnabled();
    }

    public List<Profile> listAll() {
        return profiles.findAll();
    }

    public List<Profile> versions(String profileId) {
        List<Profile> list = profiles.findVersions(normalizeId(profileId));
        if (list.isEmpty()) {
            throw notFound();
        }
        return list;
    }

    public Profile get(String profileId, int version) {
        return profiles.find(normalizeId(profileId), version).orElseThrow(ProfileService::notFound);
    }

    /**
     * Publishes the next version of a profile, or version 1 of a new one.
     *
     * For an existing profile, name/target/phase may be left out (kept from
     * the latest version), and the mode can't change: a different way of
     * reading the kit is a different profile. The new version starts
     * disabled and unverified (a draft); enabling it is a separate step.
     */
    public Profile publish(UUID adminId, String rawId, String name, String target,
                           ProfileMode mode, Integer phase, JsonNode definition) {
        String id = normalizeId(rawId);
        if (!id.matches(PROFILE_ID_PATTERN)) {
            throw badRequest("Profile ID must be 2-40 characters: A-Z, 0-9 and dashes");
        }

        Profile latest = profiles.findLatest(id).orElse(null);
        if (latest != null) {
            if (mode != null && mode != latest.mode()) {
                throw badRequest("A profile's mode can't change (" + latest.mode()
                        + "). Create a new profile ID instead.");
            }
            name = name != null ? name : latest.name();
            target = target != null ? target : latest.target();
            phase = phase != null ? phase : latest.phase();
            mode = latest.mode();
        } else if (isBlank(name) || isBlank(target) || mode == null || phase == null) {
            throw badRequest("A new profile needs name, target, mode and phase");
        }
        if (phase < 1 || phase > 3) {
            throw badRequest("phase must be 1, 2 or 3 (3 = deferred)");
        }

        List<String> problems = ProfileDefinitionValidator.problems(mode, definition);
        if (!problems.isEmpty()) {
            throw badRequest("Definition has problems: " + String.join("; ", problems));
        }

        try {
            return profiles.insertNextVersion(id, name.trim(), target.trim(), mode, phase, definition, adminId);
        } catch (DuplicateKeyException e) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Another version of " + id + " was published at the same moment. Try again.");
        }
    }

    /**
     * Switches enabled and/or verified (null = leave as is).
     *
     * Enabling a version first disables the profile's other versions, in the
     * same transaction, so exactly one is current (backed by the V6 index).
     */
    @Transactional
    public Profile setFlags(String rawId, int version, Boolean enabled, Boolean verified) {
        Profile p = get(rawId, version);
        boolean newEnabled = enabled != null ? enabled : p.enabled();
        boolean newVerified = verified != null ? verified : p.verified();

        boolean enabling = newEnabled && !p.enabled();

        // Checks first, writes after.
        if (enabling) {
            // Seeded definitions were never checked; don't let an incomplete one go live.
            List<String> problems = ProfileDefinitionValidator.problems(p.mode(), p.definition());
            if (!problems.isEmpty()) {
                throw conflict("Can't enable " + p.profileId() + " v" + version
                        + ", its definition is incomplete: " + String.join("; ", problems)
                        + ". Publish a corrected version and enable that.");
            }
        }
        if (newVerified && !p.verified() && p.isPlaceholder()) {
            throw conflict("Can't mark a placeholder definition as verified. Publish a new version "
                    + "with measured colours (without \"placeholder\": true) and verify that.");
        }

        if (enabling) {
            profiles.disableOtherVersions(p.profileId(), version);
        }
        try {
            return profiles.updateFlags(p.profileId(), version, newEnabled, newVerified);
        } catch (DuplicateKeyException e) {
            throw conflict("Another version of " + p.profileId() + " was enabled at the same moment. Try again.");
        }
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "No such profile or version");
    }

    private static ResponseStatusException badRequest(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }

    private static ResponseStatusException conflict(String message) {
        return new ResponseStatusException(HttpStatus.CONFLICT, message);
    }
}
