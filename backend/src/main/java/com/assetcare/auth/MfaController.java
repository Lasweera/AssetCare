package com.assetcare.auth;

import com.assetcare.audit.AuditLog;
import com.assetcare.audit.AuditLogRepository;
import com.assetcare.common.Errors;
import com.assetcare.common.RateLimited;
import com.assetcare.qr.QrImage;
import com.assetcare.security.AuthUser;
import com.assetcare.user.User;
import com.assetcare.user.UserRepository;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Turning two-step sign-in on and off. A stolen access token alone can do neither. */
@RestController
@RequestMapping("/api/v1/auth/mfa")
class MfaController {
    record SetupRequest(@NotNull @Size(max = 128) String password) {}

    record CodeRequest(@NotBlank @Size(max = 20) String code) {}

    record DisableRequest(@NotNull @Size(max = 128) String password, @NotBlank @Size(max = 20) String code) {}

    /** image: the address as a QR code, ready for an img element. */
    record Setup(String secret, String uri, String image) {}

    private final Mfa mfa;
    private final UserRepository users;
    private final PasswordEncoder passwords;
    private final AuditLogRepository audit;
    private final LoginThrottle throttle;

    MfaController(Mfa mfa, UserRepository users, PasswordEncoder passwords, AuditLogRepository audit,
            LoginThrottle throttle) {
        this.mfa = mfa;
        this.users = users;
        this.passwords = passwords;
        this.audit = audit;
        this.throttle = throttle;
    }

    @GetMapping
    Map<String, Boolean> status(@AuthenticationPrincipal AuthUser user) {
        return Map.of("enabled", mfa.enabled(user.id()));
    }

    @RateLimited @PostMapping("/setup")
    Setup setup(@AuthenticationPrincipal AuthUser auth, @Valid @RequestBody SetupRequest body) {
        var user = checkPassword(auth, body.password());
        if (mfa.enabled(auth.id())) throw Errors.conflict("Two-step sign-in is already on");
        var secret = mfa.prepare(auth.id());
        var label = URLEncoder.encode("AssetCare:" + user.getEmail(), StandardCharsets.UTF_8).replace("+", "%20");
        var uri = "otpauth://totp/" + label + "?secret=" + secret + "&issuer=AssetCare";
        return new Setup(secret, uri, "data:image/png;base64," + Base64.getEncoder().encodeToString(QrImage.png(uri, 240)));
    }

    @RateLimited @PostMapping("/enable")
    Map<String, List<String>> enable(@AuthenticationPrincipal AuthUser user, @Valid @RequestBody CodeRequest body) {
        if (mfa.enabled(user.id())) throw Errors.conflict("Two-step sign-in is already on");
        requireCode(user, body.code());
        var codes = mfa.enable(user.id());
        audit.save(AuditLog.of("auth.mfa_enabled", user.id()));
        return Map.of("recoveryCodes", codes);
    }

    @RateLimited @PostMapping("/disable") @ResponseStatus(HttpStatus.NO_CONTENT)
    void disable(@AuthenticationPrincipal AuthUser user, @Valid @RequestBody DisableRequest body) {
        checkPassword(user, body.password());
        requireCode(user, body.code());
        mfa.disable(user.id());
        audit.save(AuditLog.of("auth.mfa_disabled", user.id()));
    }

    private void requireCode(AuthUser auth, String code) {
        var email = users.findById(auth.id()).orElseThrow().getEmail();
        throttle.check(email);
        if (!mfa.accept(auth.id(), code)) {
            throttle.failed(email);
            throw Errors.badRequest("That code is not right");
        }
    }

    private User checkPassword(AuthUser auth, String password) {
        var user = users.findById(auth.id()).orElseThrow();
        if (!passwords.matches(password, user.getPasswordHash())) throw Errors.badRequest("Password is incorrect");
        return user;
    }
}
