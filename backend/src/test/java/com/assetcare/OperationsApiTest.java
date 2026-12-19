package com.assetcare;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import org.junit.jupiter.api.Test;

/** Support and abuse reports, platform categories, integrations, monitoring and usage totals. */
class OperationsApiTest extends ApiTestSupport {
    @Test
    void staffRunTheServiceWithoutSeeingMoreThanTheyNeed() throws Exception {
        var admin = signUp("admin@example.test");
        var support = signUp("support@example.test");
        var owner = signUp("owner@example.test");
        enableTwoStep(admin);
        enableTwoStep(support);

        var ws = ok(owner, "GET", "/workspaces", null).get(0).get("id").asString();
        var assets = "/workspaces/" + ws + "/assets";
        var asset = ok(owner, "POST", assets, Map.of("name", "Drill")).get("asset").get("id").asString();
        var label = ok(owner, "POST", assets + "/" + asset + "/qr-codes",
                Map.of("publicView", true, "publicFields", java.util.List.of("name")));
        var url = label.get("url").asString();
        var token = url.substring(url.lastIndexOf('/') + 1);

        ok(owner, "POST", "/support", Map.of("subject", "Cannot print", "message", "The label is cut off"));
        assertThat(call("POST", "/public/passports/" + token + "/report", null,
                Map.of("message", "This is mine")).status()).isEqualTo(201);

        assertThat(call("GET", "/admin/support", owner.access(), null).status()).isEqualTo(404);
        assertThat(ok(support, "GET", "/admin/me", null).get("role").asString()).isEqualTo("SUPPORT");
        assertThat(call("GET", "/admin/users", support.access(), null).status()).isEqualTo(404);
        var requests = ok(support, "GET", "/admin/support", null);
        assertThat(requests.size()).isEqualTo(2);
        var question = requests.valueStream().filter(r -> "SUPPORT".equals(r.get("kind").asString())).findFirst()
                .orElseThrow();
        ok(support, "POST", "/admin/support/" + question.get("id").asString(),
                Map.of("reply", "Choose the small size", "resolved", true));
        assertThat(ok(owner, "GET", "/support", null).get(0).get("reply").asString()).isEqualTo("Choose the small size");
        var report = requests.valueStream().filter(r -> "ABUSE".equals(r.get("kind").asString())).findFirst()
                .orElseThrow().get("id").asString();
        assertThat(call("POST", "/admin/support/" + report + "/unpublish", support.access(), null).status())
                .isEqualTo(404);
        ok(admin, "POST", "/admin/support/" + report + "/unpublish", null);
        assertThat(call("GET", "/public/passports/" + token, null, null).status()).isEqualTo(404);

        ok(admin, "POST", "/admin/categories", Map.of("name", "Garden"));
        var garden = ok(admin, "GET", "/admin/categories", null).valueStream()
                .filter(c -> "Garden".equals(c.get("name").asString())).findFirst().orElseThrow().get("id").asString();
        ok(admin, "POST", "/admin/categories/" + garden, Map.of("name", "Gardening"));
        ok(admin, "DELETE", "/admin/categories/" + garden, null);

        ok(owner, "POST", "/workspaces/" + ws + "/api-keys", Map.of("name", "Till"));
        var connected = ok(admin, "GET", "/admin/integrations", null);
        assertThat(connected.get(0).get("detail").asString()).isEqualTo("Till");
        ok(admin, "DELETE", "/admin/integrations/" + connected.get(0).get("id").asString(), null);
        assertThat(ok(admin, "GET", "/admin/integrations", null).size()).isZero();

        assertThat(ok(admin, "GET", "/admin/workspaces", null).size()).isPositive();
        assertThat(ok(admin, "GET", "/admin/notifications", null).has("emailsWaiting")).isTrue();
        ok(owner, "GET", assets + "/" + asset + "/timeline", null);
        var usage = ok(admin, "GET", "/admin/usage", null);
        assertThat(usage.get("activation").get("addedAnAsset").asLong()).isPositive();
        assertThat(usage.get("last30Days").valueStream().map(c -> c.get("name").asString()).toList())
                .contains("requests", "timeline_views");
    }
}
