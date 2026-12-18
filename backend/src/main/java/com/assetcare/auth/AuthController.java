package com.assetcare.auth;

import com.assetcare.common.AppProperties;
import com.assetcare.common.RateLimited;
import com.assetcare.security.AuthUser;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth")
class AuthController {
    private static final String COOKIE = "ac_refresh";

    record EmailRequest(@NotBlank @Email @Size(max = 254) String email) {
        EmailRequest { email = normalize(email); }
    }

    record RegisterRequest(
            @NotBlank @Email @Size(max = 254) String email,
            @NotNull @Size(min = 10, max = 128) String password,
            @NotBlank @Size(max = 80) String displayName) {
        RegisterRequest {
            email = normalize(email);
            displayName = displayName == null ? null : displayName.strip();
        }
    }

    /** code: from the authenticator app, only for accounts with two-step sign-in. */
    record LoginRequest(@NotBlank @Size(max = 254) String email, @NotNull @Size(max = 128) String password,
            @Size(max = 20) String code) {
        LoginRequest { email = normalize(email); }
    }

    record TokenRequest(@NotBlank @Size(max = 128) String token) {}

    /** Mobile clients send the refresh token here. Web clients use the cookie. */
    record RefreshRequest(@Size(max = 128) String refreshToken) {}

    record ResetRequest(@NotBlank @Size(max = 128) String token, @NotNull @Size(min = 10, max = 128) String password) {}

    record ChangePasswordRequest(
            @NotNull @Size(max = 128) String currentPassword,
            @NotNull @Size(min = 10, max = 128) String newPassword) {}

    record SessionView(UUID id, String userAgent, String ipAddress, Instant lastUsedAt, Instant createdAt,
            boolean current) {}

    private final AuthService auth;
    private final SessionRepository sessions;
    private final AppProperties properties;

    AuthController(AuthService auth, SessionRepository sessions, AppProperties properties) {
        this.auth = auth;
        this.sessions = sessions;
        this.properties = properties;
    }

    private static String normalize(String email) {
        return email == null ? null : email.strip().toLowerCase(Locale.ROOT);
    }

    @RateLimited @PostMapping("/register") @ResponseStatus(HttpStatus.ACCEPTED)
    Map<String, String> register(@Valid @RequestBody RegisterRequest body) {
        auth.register(body.email(), body.password(), body.displayName());
        return Map.of("message", "Check your email to continue");
    }

    @RateLimited @PostMapping("/resend-verification") @ResponseStatus(HttpStatus.ACCEPTED)
    Map<String, String> resend(@Valid @RequestBody EmailRequest body) {
        auth.resendVerification(body.email());
        return Map.of("message", "Check your email to continue");
    }

    @RateLimited @PostMapping("/verify-email") @ResponseStatus(HttpStatus.NO_CONTENT)
    void verifyEmail(@Valid @RequestBody TokenRequest body) {
        auth.verifyEmail(body.token());
    }

    @RateLimited @PostMapping("/login")
    ResponseEntity<Map<String, String>> login(@Valid @RequestBody LoginRequest body, HttpServletRequest request) {
        return deliver(auth.login(body.email(), body.password(), body.code(), client(request)), request);
    }

    @PostMapping("/refresh")
    ResponseEntity<Map<String, String>> refresh(
            @Valid @RequestBody(required = false) RefreshRequest body,
            @CookieValue(name = COOKIE, required = false) String cookie,
            HttpServletRequest request) {
        // The cookie is only honoured with the X-Client header, which a cross-site
        // form cannot set and CORS only allows from our own web origin.
        var presented = isWeb(request) ? cookie : body == null ? null : body.refreshToken();
        return deliver(auth.refresh(presented, client(request)), request);
    }

    @PostMapping("/logout")
    ResponseEntity<Void> logout(@AuthenticationPrincipal AuthUser user) {
        auth.revokeSession(user.id(), user.sessionId());
        return ResponseEntity.noContent()
                .header(HttpHeaders.SET_COOKIE, cookie("", Duration.ZERO))
                .build();
    }

    @RateLimited @PostMapping("/forgot-password") @ResponseStatus(HttpStatus.ACCEPTED)
    Map<String, String> forgot(@Valid @RequestBody EmailRequest body) {
        auth.forgotPassword(body.email());
        return Map.of("message", "If the account exists, a reset link has been sent");
    }

    @RateLimited @PostMapping("/reset-password") @ResponseStatus(HttpStatus.NO_CONTENT)
    void reset(@Valid @RequestBody ResetRequest body) {
        auth.resetPassword(body.token(), body.password());
    }

    @RateLimited @PostMapping("/change-password") @ResponseStatus(HttpStatus.NO_CONTENT)
    void change(@AuthenticationPrincipal AuthUser user, @Valid @RequestBody ChangePasswordRequest body) {
        auth.changePassword(user, body.currentPassword(), body.newPassword());
    }

    @GetMapping("/sessions")
    List<SessionView> list(@AuthenticationPrincipal AuthUser user) {
        return sessions.findOpen(user.id()).stream()
                .map(s -> new SessionView(s.getId(), s.getUserAgent(), s.getIpAddress(), s.getLastUsedAt(),
                        s.getCreatedAt(), s.getId().equals(user.sessionId())))
                .toList();
    }

    @DeleteMapping("/sessions/{id}") @ResponseStatus(HttpStatus.NO_CONTENT)
    void revoke(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id) {
        auth.revokeSession(user.id(), id);
    }

    private static boolean isWeb(HttpServletRequest request) {
        return "web".equals(request.getHeader("X-Client"));
    }

    private static AuthService.Client client(HttpServletRequest request) {
        var agent = request.getHeader(HttpHeaders.USER_AGENT);
        if (agent != null && agent.length() > 256) agent = agent.substring(0, 256);
        return new AuthService.Client(request.getRemoteAddr(), agent);
    }

    private String cookie(String value, Duration maxAge) {
        return ResponseCookie.from(COOKIE, value)
                .httpOnly(true)
                .sameSite("Strict")
                .secure(properties.cookieSecure())
                .path("/api/v1/auth")
                .maxAge(maxAge)
                .build()
                .toString();
    }

    /** Web gets the refresh token only as an HttpOnly cookie, out of reach of scripts. */
    private ResponseEntity<Map<String, String>> deliver(AuthService.Issued issued, HttpServletRequest request) {
        if (!isWeb(request)) {
            return ResponseEntity.ok(Map.of(
                    "accessToken", issued.accessToken(), "refreshToken", issued.refreshToken()));
        }
        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, cookie(issued.refreshToken(), AuthService.SESSION_LIFETIME))
                .body(Map.of("accessToken", issued.accessToken()));
    }
}
