package com.assetcare;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** What a person opens most, and how they arrange their home screen. */
class FrequentHomeApiTest extends ApiTestSupport {
    @Test
    void eachPersonGetsTheirOwnOrder() throws Exception {
        var owner = signUp("owner@example.test");
        var other = signUp("other@example.test");
        var ws = ok(owner, "GET", "/workspaces", null).get(0).get("id").asString();
        var base = "/workspaces/" + ws;
        var drill = ok(owner, "POST", base + "/assets", Map.of("name", "Drill")).get("asset").get("id").asString();
        var saw = ok(owner, "POST", base + "/assets", Map.of("name", "Saw")).get("asset").get("id").asString();

        assertThat(ok(owner, "GET", base + "/home", null).get("frequent").size()).isZero();
        ok(owner, "POST", base + "/assets/" + drill + "/opened", null);
        ok(owner, "POST", base + "/assets/" + saw + "/opened", null);
        ok(owner, "POST", base + "/assets/" + saw + "/opened", null);
        assertThat(ok(owner, "GET", base + "/home", null).get("frequent").valueStream()
                .map(i -> i.get("assetName").asString()).toList()).isEqualTo(List.of("Saw", "Drill"));
        assertThat(call("POST", base + "/assets/" + saw + "/opened", other.access(), null).status()).isEqualTo(404);

        ok(owner, "PATCH", "/users/me", Map.of("homeLayout", "frequent,-activity"));
        assertThat(ok(owner, "GET", "/users/me", null).get("homeLayout").asString()).isEqualTo("frequent,-activity");
        assertThat(call("PATCH", "/users/me", owner.access(), Map.of("homeLayout", "<b>")).status()).isEqualTo(400);
    }
}
