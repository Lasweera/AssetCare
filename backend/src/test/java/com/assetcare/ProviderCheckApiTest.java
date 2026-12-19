package com.assetcare;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/** An administrator checks a provider, and the owner's records then say so. Also the new reminders. */
class ProviderCheckApiTest extends ApiTestSupport {
    @Test
    void aCheckedProviderShowsOnTheRecordAndRemindersArrive() throws Exception {
        var admin = signUp("admin@example.test");
        var owner = signUp("owner@example.test");
        var provider = signUp("fixer@example.test");
        enableTwoStep(admin);

        ok(provider, "PUT", "/users/me/provider-verification",
                Map.of("providerName", "Fix Ltd", "evidence", "Registration PV-1"));
        assertThat(call("GET", "/admin/provider-verifications", owner.access(), null).status()).isEqualTo(404);
        var request = ok(admin, "GET", "/admin/provider-verifications", null).get(0);
        assertThat(request.get("status").asString()).isEqualTo("PENDING");
        ok(admin, "POST", "/admin/provider-verifications/" + request.get("userId").asString(),
                Map.of("status", "ORGANISATION_VERIFIED", "note", "Register checked"));

        var ws = ok(owner, "GET", "/workspaces", null).get(0).get("id").asString();
        var base = "/workspaces/" + ws + "/assets";
        var asset = ok(owner, "POST", base, Map.of("name", "Pump")).get("asset").get("id").asString();
        var path = base + "/" + asset;
        var repair = path + "/repairs/" + ok(owner, "POST", path + "/repairs", Map.of("issue", "Leak"))
                .get("id").asString();
        var job = "/service-jobs/" + ok(owner, "POST", repair + "/invitations",
                Map.of("providerEmail", "fixer@example.test")).get("id").asString();
        ok(provider, "POST", job + "/accept", null);
        ok(provider, "POST", job + "/diagnosis", Map.of("diagnosis", "Seal", "providerName", "Fix Ltd",
                "estimate", Map.of("partsCost", 100, "currency", "LKR")));
        ok(owner, "POST", repair + "/approval", Map.of("approved", true));
        ok(provider, "POST", job + "/complete", Map.of("actions", "New seal",
                "cost", Map.of("partsCost", 100, "currency", "LKR")));
        assertThat(ok(owner, "POST", repair + "/review", Map.of("approved", true)).get("verification").asString())
                .isEqualTo("ORGANIZATION_VERIFIED");

        ok(owner, "POST", path + "/warranties", Map.of("name", "Maker", "type", "MANUFACTURER"));
        jdbc.sql("update warranty set created_at = now() - interval '2 days'").update();
        // Someone else does the work; the person who did it is not told.
        var helper = signUp("helper@example.test");
        var home = ok(owner, "POST", "/workspaces", Map.of("name", "Home", "type", "HOUSEHOLD")).get("id").asString();
        ok(owner, "POST", "/workspaces/" + home + "/invitations",
                Map.of("email", "helper@example.test", "role", "MEMBER"));
        ok(helper, "POST", "/invitations/accept", Map.of("token", mailedToken("helper@example.test")));
        var shared = "/workspaces/" + home + "/assets";
        var mower = shared + "/" + ok(owner, "POST", shared, Map.of("name", "Mower")).get("asset").get("id").asString();
        ok(helper, "POST", mower + "/maintenance-records", Map.of("title", "Grease", "status", "COMPLETED",
                "work", Map.of("completedAt", java.time.Instant.now().toString())));
        ok(owner, "POST", "/notifications/refresh", null);
        var types = ok(owner, "GET", "/notifications", null).get("items").valueStream()
                .map(n -> n.get("type").asString()).toList();
        assertThat(types).contains("warranty.document_missing", "maintenance.completed");
    }
}
