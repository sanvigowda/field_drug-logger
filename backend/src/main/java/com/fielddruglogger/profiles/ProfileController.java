package com.fielddruglogger.profiles;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import com.fielddruglogger.security.CurrentUser;
import com.fielddruglogger.users.Role;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import tools.jackson.databind.JsonNode;

/**
 * Test profiles. Reading: any logged-in user. Publishing and switching
 * flags: ADMIN only (enforced in SecurityConfig for POST/PATCH).
 */
@RestController
@RequestMapping("/api/profiles")
public class ProfileController {

    private final ProfileService service;

    public ProfileController(ProfileService service) {
        this.service = service;
    }

    /**
     * Default: the profiles operators can use now (one enabled version each).
     * all=true (ADMIN): every version of every profile, disabled ones included.
     */
    @GetMapping
    public List<Profile> list(@AuthenticationPrincipal CurrentUser me,
                              @RequestParam(defaultValue = "false") boolean all) {
        if (!all) {
            return service.listEnabled();
        }
        if (me.role() != Role.ADMIN) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "all=true is for admins");
        }
        return service.listAll();
    }

    @GetMapping("/{profileId}/versions")
    public List<Profile> versions(@PathVariable String profileId) {
        return service.versions(profileId);
    }

    /** One exact version: what an old record was classified with. */
    @GetMapping("/{profileId}/versions/{version}")
    public Profile version(@PathVariable String profileId, @PathVariable int version) {
        return service.get(profileId, version);
    }

    /** Fields other than definition may be left out for an existing profile. */
    public record PublishRequest(
            @Size(min = 1, max = 200) String name,
            @Size(min = 1, max = 200) String target,
            ProfileMode mode,
            Integer phase,
            @NotNull JsonNode definition) {
    }

    @PostMapping("/{profileId}/versions")
    @ResponseStatus(HttpStatus.CREATED)
    public Profile publish(@AuthenticationPrincipal CurrentUser me, @PathVariable String profileId,
                           @Valid @RequestBody PublishRequest req) {
        return service.publish(me.id(), profileId, req.name(), req.target(), req.mode(),
                req.phase(), req.definition());
    }

    public record FlagsRequest(Boolean enabled, Boolean verified) {
    }

    @PatchMapping("/{profileId}/versions/{version}")
    public Profile setFlags(@PathVariable String profileId, @PathVariable int version,
                            @RequestBody FlagsRequest req) {
        return service.setFlags(profileId, version, req.enabled(), req.verified());
    }
}
