package com.assetcare.user;

import com.assetcare.common.Errors;
import com.assetcare.security.AuthUser;
import com.assetcare.workspace.AccessService;
import com.assetcare.workspace.Permission;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.time.ZoneId;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/users/me")
class UserController {
    record Profile(UUID id, String email, String displayName, String language,
            String currency, String timeZone, String dateFormat, String units, String theme, boolean largeText,
            boolean reducedMotion, UUID defaultWorkspaceId, String homeLayout, Instant createdAt) {
        static Profile of(User u) {
            return new Profile(u.getId(), u.getEmail(), u.getDisplayName(), u.getLanguage(),
                    u.getCurrency(), u.getTimeZone(), u.getDateFormat(), u.getUnits(), u.getTheme(),
                    u.isLargeText(), u.isReducedMotion(), u.getDefaultWorkspaceId(),
                    u.getHomeLayout(), u.getCreatedAt());
        }
    }

    record ProfileUpdate(
            @Size(min = 1, max = 80) String displayName,
            @Pattern(regexp = "en|si|ta") String language,
            @Pattern(regexp = "[A-Z]{3}") String currency,
            String timeZone,
            @Pattern(regexp = "AUTO|DMY|MDY|YMD") String dateFormat,
            @Pattern(regexp = "METRIC|IMPERIAL") String units,
            @Pattern(regexp = "SYSTEM|LIGHT|DARK") String theme,
            Boolean largeText,
            Boolean reducedMotion,
            UUID defaultWorkspaceId,
            /* Home screen sections in order, hidden ones with a minus: "added,-activity". */
            @Size(max = 200) @Pattern(regexp = "(-?[a-z]+(,-?[a-z]+)*)?") String homeLayout) {
        ProfileUpdate {
            displayName = displayName == null ? null : displayName.strip();
        }
    }

    private final UserRepository users;

    private final AccessService access;

    UserController(UserRepository users, AccessService access) {
        this.users = users;
        this.access = access;
    }

    @GetMapping
    Profile me(@AuthenticationPrincipal AuthUser auth) {
        return Profile.of(users.findById(auth.id()).orElseThrow());
    }

    @PatchMapping
    Profile update(@AuthenticationPrincipal AuthUser auth, @Valid @RequestBody ProfileUpdate body) {
        if (body.timeZone() != null && !ZoneId.getAvailableZoneIds().contains(body.timeZone())) {
            throw Errors.badRequest("Unknown time zone");
        }
        if (body.defaultWorkspaceId() != null) {
            access.require(auth.id(), body.defaultWorkspaceId(), Permission.READ_ASSETS);
        }
        var user = users.findById(auth.id()).orElseThrow();
        user.updateProfile(body.displayName(), body.language(), body.currency(), body.timeZone());
        user.updateDisplay(body.dateFormat(), body.units(), body.theme(), body.largeText(), body.reducedMotion(),
                body.defaultWorkspaceId());
        user.arrangeHome(body.homeLayout());
        return Profile.of(users.saveAndFlush(user));
    }
}
