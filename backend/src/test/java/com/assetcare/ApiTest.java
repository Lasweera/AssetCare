package com.assetcare;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

class ApiTest extends ApiTestSupport {
    private String createWorkspace(Tokens owner) {
        var reply = call("POST", "/workspaces", owner.access(), Map.of("name", "Studio", "type", "BUSINESS"));
        assertThat(reply.status()).isEqualTo(201);
        return reply.body().get("id").asString();
    }

    private String invite(Tokens owner, String workspace, String email, String role) {
        var reply = call("POST", "/workspaces/" + workspace + "/invitations", owner.access(),
                Map.of("email", email, "role", role));
        assertThat(reply.status()).isEqualTo(201);
        assertThat(reply.body().has("tokenHash")).isFalse();
        return mailedToken(email);
    }

    @Test
    void reportsHealthAndProtectsOtherRoutes() {
        assertThat(call("GET", "/health", null, null).status()).isEqualTo(200);
        assertThat(call("GET", "/users/me", null, null).status()).isEqualTo(401);
        assertThat(call("GET", "/users/me", "not-a-token", null).status()).isEqualTo(401);
    }

    @Test
    void requiresAVerifiedEmailAndCreatesAPersonalWorkspace() {
        register("ann@example.com");
        var credentials = Map.of("email", "ann@example.com", "password", PASSWORD);
        assertThat(call("POST", "/auth/login", null, credentials).status()).isEqualTo(401);

        var token = Map.of("token", mailedToken("ann@example.com"));
        assertThat(call("POST", "/auth/verify-email", null, token).status()).isEqualTo(204);
        assertThat(call("POST", "/auth/verify-email", null, token).status()).isEqualTo(400);

        var session = signIn("ann@example.com", PASSWORD);
        var workspaces = call("GET", "/workspaces", session.access(), null).body();
        assertThat(workspaces).hasSize(1);
        assertThat(workspaces.get(0).get("type").asString()).isEqualTo("PERSONAL");
        assertThat(workspaces.get(0).get("role").asString()).isEqualTo("OWNER");
    }

    @Test
    void rejectsUnknownFieldsAndShortPasswords() {
        assertThat(call("POST", "/auth/register", null, Map.of(
                "email", "a@example.com", "password", PASSWORD, "displayName", "A", "role", "OWNER")).status())
                .isEqualTo(400);
        assertThat(call("POST", "/auth/register", null, Map.of(
                "email", "a@example.com", "password", "short", "displayName", "A")).status())
                .isEqualTo(400);
    }

    @Test
    void updatesTheProfile() {
        var ann = signUp("ann@example.com");
        var reply = call("PATCH", "/users/me", ann.access(), Map.of("currency", "USD"));
        assertThat(reply.status()).isEqualTo(200);
        assertThat(reply.body().get("currency").asString()).isEqualTo("USD");
        assertThat(reply.body().has("passwordHash")).isFalse();
        assertThat(call("PATCH", "/users/me", ann.access(), Map.of("timeZone", "Mars/Base")).status())
                .isEqualTo(400);
    }

    @Test
    void answersTheSameForATakenOrUnknownEmail() {
        signUp("ann@example.com");
        register("ann@example.com");
        assertThat(call("POST", "/auth/forgot-password", null, Map.of("email", "nobody@example.com")).status())
                .isEqualTo(202);
    }

    @Test
    void rotatesRefreshTokensAndEndsTheSessionOnReuse() {
        var first = signUp("ann@example.com");
        var second = call("POST", "/auth/refresh", null, Map.of("refreshToken", first.refresh()));
        assertThat(second.status()).isEqualTo(200);
        assertThat(call("POST", "/auth/refresh", null, Map.of("refreshToken", first.refresh())).status())
                .isEqualTo(401);
        assertThat(call("POST", "/auth/refresh", null,
                Map.of("refreshToken", second.body().get("refreshToken").asString())).status()).isEqualTo(401);
        assertThat(call("GET", "/users/me", second.body().get("accessToken").asString(), null).status())
                .isEqualTo(401);
    }

    @Test
    void keepsTheWebRefreshTokenInAnHttpOnlyCookie() {
        signUp("ann@example.com");
        var login = call("POST", "/auth/login", null,
                Map.of("email", "ann@example.com", "password", PASSWORD), "X-Client", "web");
        assertThat(login.body().has("refreshToken")).isFalse();
        var header = login.raw().headers().firstValue("set-cookie").orElseThrow();
        assertThat(header).contains("HttpOnly", "SameSite=Strict", "Secure");
        var cookie = header.split(";")[0];

        assertThat(call("POST", "/auth/refresh", null, null, "Cookie", cookie).status()).isEqualTo(401);
        assertThat(call("POST", "/auth/refresh", null, null, "Cookie", cookie, "X-Client", "web").status())
                .isEqualTo(200);
    }

    @Test
    void signsOutEverySessionOnPasswordReset() {
        var old = signUp("ann@example.com");
        call("POST", "/auth/forgot-password", null, Map.of("email", "ann@example.com"));
        assertThat(call("POST", "/auth/reset-password", null,
                Map.of("token", mailedToken("ann@example.com"), "password", "a-new-long-password")).status())
                .isEqualTo(204);
        assertThat(call("GET", "/users/me", old.access(), null).status()).isEqualTo(401);
        signIn("ann@example.com", "a-new-long-password");
    }

    @Test
    void keepsTheCurrentSessionOnPasswordChange() {
        var first = signUp("ann@example.com");
        var second = signIn("ann@example.com", PASSWORD);
        assertThat(call("POST", "/auth/change-password", first.access(),
                Map.of("currentPassword", PASSWORD, "newPassword", "a-new-long-password")).status())
                .isEqualTo(204);
        assertThat(call("GET", "/users/me", first.access(), null).status()).isEqualTo(200);
        assertThat(call("GET", "/users/me", second.access(), null).status()).isEqualTo(401);
        assertThat(call("GET", "/auth/sessions", first.access(), null).body()).hasSize(1);
        assertThat(call("POST", "/auth/logout", first.access(), null).status()).isEqualTo(204);
        assertThat(call("GET", "/users/me", first.access(), null).status()).isEqualTo(401);
    }

    @Test
    void hidesAWorkspaceFromNonMembers() {
        var owner = signUp("owner@example.com");
        var outsider = signUp("outsider@example.com");
        var workspace = createWorkspace(owner);

        for (var path : new String[] {"", "/members", "/invitations"}) {
            assertThat(call("GET", "/workspaces/" + workspace + path, outsider.access(), null).status())
                    .isEqualTo(404);
        }
        assertThat(call("PATCH", "/workspaces/" + workspace, outsider.access(), Map.of("name", "Taken")).status())
                .isEqualTo(404);
    }

    @Test
    void acceptsAnInvitationOnlyForTheInvitedEmail() {
        var owner = signUp("owner@example.com");
        var staff = signUp("staff@example.com");
        var other = signUp("other@example.com");
        var workspace = createWorkspace(owner);
        var token = Map.of("token", invite(owner, workspace, "staff@example.com", "STAFF"));

        assertThat(call("POST", "/invitations/accept", other.access(), token).status()).isEqualTo(404);
        assertThat(call("POST", "/invitations/accept", staff.access(), token).status()).isEqualTo(204);
        assertThat(call("GET", "/workspaces/" + workspace, staff.access(), null).status()).isEqualTo(200);
        assertThat(call("GET", "/workspaces/" + workspace + "/members", staff.access(), null).status())
                .isEqualTo(403);
    }

    @Test
    void stopsAnAdminActingOnTheOwner() {
        var owner = signUp("owner@example.com");
        var admin = signUp("admin@example.com");
        var workspace = createWorkspace(owner);
        var token = invite(owner, workspace, "admin@example.com", "ADMIN");
        call("POST", "/invitations/accept", admin.access(), Map.of("token", token));

        var members = call("GET", "/workspaces/" + workspace + "/members", admin.access(), null).body();
        var ownerId = members.valueStream()
                .filter(m -> m.get("role").asString().equals("OWNER"))
                .findFirst().orElseThrow().get("id").asString();

        assertThat(call("DELETE", "/workspaces/" + workspace + "/members/" + ownerId, admin.access(), null)
                .status()).isEqualTo(403);
        assertThat(call("POST", "/workspaces/" + workspace + "/invitations", admin.access(),
                Map.of("email", "x@example.com", "role", "ADMIN")).status()).isEqualTo(403);
    }

    @Test
    void refusesToRewriteTheAuditLog() {
        signUp("ann@example.com");
        assertThatThrownBy(() -> jdbc.sql("DELETE FROM audit_log").update()).hasMessageContaining("append-only");
    }
}
