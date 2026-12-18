package com.assetcare;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** The home screen figures and the workspace-wide lists. */
class HomeApiTest extends ApiTestSupport {
    @Test
    void homeAndListsCoverTheWorkspaceAndNoOther() {
        var owner = signUp("home@example.test").access();
        var workspace = call("GET", "/workspaces", owner, null).body().get(0).get("id").asString();
        var base = "/workspaces/" + workspace;
        var asset = call("POST", base + "/assets", owner, Map.of("name", "Generator")).body().get("asset").get("id")
                .asString();
        var path = base + "/assets/" + asset;
        call("POST", path + "/warranties", owner,
                Map.of("name", "Maker", "type", "MANUFACTURER", "endsOn", LocalDate.now().plusYears(1).toString()));
        call("POST", path + "/purchases", owner, Map.of("price", 1500, "currency", "LKR"));
        var repair = call("POST", path + "/repairs", owner, Map.of("issue", "Will not start")).body().get("id")
                .asString();
        call("POST", path + "/repairs/" + repair + "/invitations", owner, Map.of("providerEmail", "fixer@example.test"));

        var home = call("GET", base + "/home", owner, null).body();
        assertThat(home.get("activeWarranties").asInt()).isEqualTo(1);
        assertThat(home.get("added").get(0).get("assetName").asString()).isEqualTo("Generator");
        assertThat(home.get("activity")).isNotEmpty();
        assertThat(home.get("ownershipCost").get(0).get("total").asDouble()).isEqualTo(1500);
        assertThat(call("GET", base + "/warranties", owner, null).body().get(0).get("state").asString())
                .isEqualTo("ACTIVE");
        assertThat(call("GET", base + "/service-providers", owner, null).body().get(0).get("email").asString())
                .isEqualTo("fixer@example.test");

        var repairs = call("GET", path + "/timeline?kind=repair", owner, null).body().get("items");
        assertThat(repairs).isNotEmpty().allSatisfy(e -> assertThat(e.get("type").asString()).startsWith("repair."));
        assertThat(repairs.get(0).get("actorName").asString()).isNotBlank();

        var other = signUp("nosy@example.test").access();
        for (var endpoint : new String[] {"/home", "/warranties", "/service-providers"}) {
            assertThat(call("GET", base + endpoint, other, null).status()).isEqualTo(404);
        }
    }
}
