package com.assetcare;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

class SecurityApiTest extends ApiTestSupport {
    @Autowired @Qualifier("requestMappingHandlerMapping") RequestMappingHandlerMapping routes;

    private record Route(String method, String path) {}

    private ArrayList<Route> routes() {
        var all = new ArrayList<Route>();
        routes.getHandlerMethods().forEach((mapping, handler) -> {
            if (!handler.getBeanType().getPackageName().startsWith("com.assetcare")) return;
            for (var method : mapping.getMethodsCondition().getMethods()) {
                for (var pattern : mapping.getPatternValues()) all.add(new Route(method.name(), pattern));
            }
        });
        return all;
    }

    private static String fill(String path, String workspaceId) {
        return path.replace("{workspaceId}", workspaceId).replace("{key}", "assets")
                .replaceAll("\\{[^}]+}", UUID.randomUUID().toString()).replaceFirst("^/api/v1", "");
    }

    /** Covers every route, so a new one that forgets its check fails here. */
    @Test
    void noRouteAnswersAStrangerOrSomeoneFromAnotherWorkspace() {
        var owner = signUp("owner@example.com");
        var ws = call("GET", "/workspaces", owner.access(), null).body().get(0).get("id").asString();
        var outsider = signUp("outsider@example.com");
        var leaks = new ArrayList<String>();
        var checked = 0;
        for (var route : routes()) {
            var path = fill(route.path(), ws);
            var open = route.path().startsWith("/api/v1/public/") || route.path().equals("/api/v1/health")
                    || route.path().matches("/api/v1/auth/(register|resend-verification|verify-email|login|refresh|forgot-password|reset-password)");
            if (open) continue;
            var body = route.method().equals("GET") || route.method().equals("DELETE") ? null : Map.of();
            var anonymous = call(route.method(), path, null, body).status();
            if (anonymous != 401) leaks.add("anonymous " + route + " " + anonymous);
            if (!route.path().contains("{workspaceId}")) continue;
            checked++;
            // 404 hides the workspace. 400 or 415 means the request was rejected before it was read.
            var status = call(route.method(), path, outsider.access(), body).status();
            if (status != 404 && status != 400 && status != 415) leaks.add("outsider " + route + " " + status);
        }
        assertThat(checked).isGreaterThan(80);
        assertThat(leaks).isEmpty();
    }

    @Test
    void sendsSecurityHeadersAndRefusesOversizedBodies() {
        var reply = call("GET", "/health", null, null);
        var headers = reply.raw().headers();
        assertThat(headers.firstValue("Content-Security-Policy").orElse("")).contains("default-src 'none'");
        assertThat(headers.firstValue("X-Content-Type-Options").orElse("")).isEqualTo("nosniff");
        assertThat(headers.firstValue("Referrer-Policy").orElse("")).isEqualTo("no-referrer");
        assertThat(headers.firstValue("X-Request-Id")).isPresent();
        var huge = Map.of("email", "a@example.com", "password", "x".repeat(2_000_000));
        assertThat(call("POST", "/auth/login", null, huge).status()).isEqualTo(413);
        assertThat(call("GET", "/actuator/env", null, null).status()).isIn(401, 404);
    }

    @Test
    void slowsGuessingAgainstOneAddress() {
        var wrong = Map.of("email", "victim@example.com", "password", "not-the-password");
        var last = 0;
        for (var i = 0; i < 21; i++) last = call("POST", "/auth/login", null, wrong).status();
        assertThat(last).isEqualTo(429);
    }

    @Test
    void accountCanBeExportedAndClosed() {
        var user = signUp("leaver@example.com");
        var export = call("GET", "/users/me/export", user.access(), null);
        assertThat(export.status()).isEqualTo(200);
        assertThat(export.body().toString()).contains("leaver@example.com").doesNotContain("password");
        assertThat(call("POST", "/users/me/close", user.access(), Map.of("password", "wrong-password")).status())
                .isEqualTo(400);
        assertThat(call("POST", "/users/me/close", user.access(), Map.of("password", PASSWORD)).status())
                .isEqualTo(204);
        assertThat(call("GET", "/users/me", user.access(), null).status()).isEqualTo(401);
        assertThat(jdbc.sql("select count(*) from users where email = 'leaver@example.com'")
                .query(Long.class).single()).isZero();
        // The address is free again.
        signUp("leaver@example.com");
    }
}
