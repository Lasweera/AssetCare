package com.assetcare;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/** Asset details, own statuses, limited access, chosen photographs and notification choices. */
class RecordsApiTest extends ApiTestSupport {
    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1a, '\n', 0, 0, 0, 0};

    private JsonNode ok(Tokens who, String method, String path, Object body) {
        var reply = call(method, path, who.access(), body);
        assertThat(reply.status()).as(method + " " + path + " " + reply.raw().body()).isIn(200, 201, 204);
        return reply.body();
    }

    private int status(Tokens who, String method, String path, Object body) {
        return call(method, path, who.access(), body).status();
    }

    private String personal(Tokens who) {
        return ok(who, "GET", "/workspaces", null).get(0).get("id").asString();
    }

    /** Invites, accepts, and returns the membership id. */
    private String join(Tokens owner, String workspace, Tokens guest, String email, String role) {
        ok(owner, "POST", "/workspaces/" + workspace + "/invitations", Map.of("email", email, "role", role));
        ok(guest, "POST", "/invitations/accept", Map.of("token", mailedToken(email)));
        return ok(owner, "GET", "/workspaces/" + workspace + "/members", null).valueStream()
                .filter(m -> m.get("email").asString().equals(email)).findFirst().orElseThrow()
                .get("id").asString();
    }

    private String add(Tokens who, String base, Map<String, Object> asset) {
        return ok(who, "POST", base + "/assets", asset).get("asset").get("id").asString();
    }

    @Test
    void detailsAndOwnStatuses() {
        var owner = signUp("own@example.test");
        var base = "/workspaces/" + personal(owner);
        ok(owner, "POST", base + "/statuses", Map.of("name", "Lent to family", "base", "IN_USE"));
        assertThat(status(owner, "POST", base + "/statuses", Map.of("name", "Lent to family", "base", "ACTIVE")))
                .isEqualTo(409);
        var id = add(owner, base, Map.of("name", "Drill", "brand", "Makita", "assetType", "Power tool",
                "acquisitionMethod", "GIFT", "ownershipStatus", "OWNED", "statusLabel", "Lent to family"));
        var asset = ok(owner, "GET", base + "/assets/" + id, null);
        assertThat(asset.get("status").asString()).isEqualTo("IN_USE");
        assertThat(asset.get("statusLabel").asString()).isEqualTo("Lent to family");
        assertThat(asset.get("assetType").asString()).isEqualTo("Power tool");
        assertThat(status(owner, "POST", base + "/assets", Map.of("name", "Saw", "statusLabel", "Nope")))
                .isEqualTo(400);
        assertThat(ok(owner, "GET", base + "/product-suggestions?q=Dri", null).get(0).get("brand").asString())
                .isEqualTo("Makita");

        // Changing the built-in status alone drops the name that no longer fits.
        ok(owner, "PUT", base + "/assets/" + id, Map.of("name", "Drill", "status", "LOST",
                "statusLabel", "Lent to family", "version", asset.get("version").asLong()));
        var lost = ok(owner, "GET", base + "/assets/" + id, null);
        assertThat(lost.get("status").asString()).isEqualTo("LOST");
        assertThat(lost.get("statusLabel").isNull()).isTrue();
        ok(owner, "PUT", base + "/assets/" + id, Map.of("name", "Drill", "statusLabel", "Lent to family",
                "version", lost.get("version").asLong()));

        var statusId = ok(owner, "GET", base + "/statuses", null).get(0).get("id").asString();
        ok(owner, "DELETE", base + "/statuses/" + statusId, null);
        assertThat(ok(owner, "GET", base + "/assets/" + id, null).get("statusLabel").isNull()).isTrue();
    }

    @Test
    void sharedAssetsAndNothingElse() {
        var owner = signUp("parent@example.test");
        var child = signUp("child@example.test");
        var ws = ok(owner, "POST", "/workspaces", Map.of("name", "Home", "type", "HOUSEHOLD")).get("id").asString();
        var base = "/workspaces/" + ws;
        var bike = add(owner, base, Map.of("name", "Bike"));
        var safe = add(owner, base, Map.of("name", "Safe"));
        var member = join(owner, ws, child, "child@example.test", "STAFF");
        assertThat(status(child, "GET", base + "/assets/" + bike, null)).isEqualTo(403);

        ok(owner, "PUT", base + "/members/" + member + "/access",
                Map.of("shares", List.of(Map.of("assetId", bike, "canWrite", true))));
        assertThat(ok(child, "GET", base + "/shared-assets", null)).hasSize(1);
        ok(child, "GET", base + "/assets/" + bike, null);
        ok(child, "POST", base + "/assets/" + bike + "/maintenance-plans",
                Map.of("title", "Oil the chain", "kind", "ONE_TIME",
                        "nextDueOn", java.time.LocalDate.now().plusDays(3).toString()));
        assertThat(status(child, "GET", base + "/assets/" + safe, null)).isEqualTo(403);
        assertThat(status(child, "GET", base + "/assets", null)).isEqualTo(403);
        assertThat(status(child, "DELETE", base + "/assets/" + bike, null)).isEqualTo(403);
        assertThat(status(child, "POST", base + "/assets/" + bike + "/transfers",
                Map.of("recipientEmail", "x@example.test"))).isEqualTo(403);
        assertThat(status(child, "PUT", base + "/members/" + member + "/access", Map.of("shares", List.of())))
                .isEqualTo(403);
    }

    @Test
    void aLimitedManagerSeesOnlyTheirPlace() {
        var boss = signUp("boss@example.test");
        var lead = signUp("lead@example.test");
        var ws = ok(boss, "POST", "/workspaces", Map.of("name", "Firm", "type", "BUSINESS")).get("id").asString();
        var base = "/workspaces/" + ws;
        var shop = ok(boss, "POST", base + "/locations", Map.of("name", "Shop")).get("id").asString();
        var till = add(boss, base, Map.of("name", "Till"));
        var van = add(boss, base, Map.of("name", "Van"));
        ok(boss, "POST", base + "/assets/" + till + "/movements", Map.of("toLocationId", shop));
        var member = join(boss, ws, lead, "lead@example.test", "MANAGER");
        ok(lead, "GET", base + "/assets", null);

        ok(boss, "PUT", base + "/members/" + member + "/access",
                Map.of("limitLocationId", shop, "shares", List.of()));
        assertThat(status(lead, "GET", base + "/assets", null)).isEqualTo(403);
        assertThat(status(lead, "GET", base + "/home", null)).isEqualTo(403);
        assertThat(ok(lead, "GET", base + "/shared-assets", null)).hasSize(1);
        ok(lead, "GET", base + "/assets/" + till, null);
        assertThat(status(lead, "GET", base + "/assets/" + van, null)).isEqualTo(403);
        assertThat(status(boss, "DELETE", base + "/locations/" + shop, null)).isEqualTo(409);
    }

    @Test
    void onlyChosenPhotographsAreHandedOver() {
        var seller = signUp("seller@example.test");
        var buyer = signUp("buyer@example.test");
        var from = personal(seller);
        var to = personal(buyer);
        var path = "/workspaces/" + from + "/assets/" + add(seller, "/workspaces/" + from, Map.of("name", "Camera"));
        var first = upload(path + "/documents", seller.access(), "a.png", PNG, Map.of("type", "PHOTO"))
                .body().get("id").asString();
        upload(path + "/documents", seller.access(), "b.png", PNG, Map.of("type", "PHOTO"));
        var transfer = ok(seller, "POST", path + "/transfers",
                Map.of("recipientEmail", "buyer@example.test", "photoIds", List.of(first))).get("id").asString();
        var asset = ok(buyer, "POST", "/transfers/" + transfer + "/accept", Map.of("workspaceId", to))
                .get("assetId").asString();
        var theirs = "/workspaces/" + to + "/assets/" + asset + "/documents";
        var documents = ok(buyer, "GET", theirs, null);
        assertThat(documents).hasSize(1);
        assertThat(documents.get(0).get("id").asString()).isEqualTo(first);
    }

    @Test
    void pushChoiceAndReadingSwitch() {
        var user = signUp("choice@example.test");
        ok(user, "PUT", "/notification-settings", Map.of("remindDaysBefore", 30, "mutedWorkspaces", List.of(),
                "categories", List.of(Map.of("category", "REPAIR", "inApp", true, "email", false, "push", false))));
        // A client that does not send push leaves the choice alone.
        ok(user, "PUT", "/notification-settings", Map.of("remindDaysBefore", 30, "mutedWorkspaces", List.of(),
                "categories", List.of(Map.of("category", "REPAIR", "inApp", true, "email", true))));
        var repair = ok(user, "GET", "/notification-settings", null).get("categories").valueStream()
                .filter(c -> c.get("category").asString().equals("REPAIR")).findFirst().orElseThrow();
        assertThat(repair.get("push").asBoolean()).isFalse();

        ok(user, "PUT", "/users/me/consents/AUTOMATIC_READING", Map.of("granted", false));
        var base = "/workspaces/" + personal(user);
        var path = base + "/assets/" + add(user, base, Map.of("name", "Radio"));
        var document = upload(path + "/documents", user.access(), "a.png", PNG, Map.of("type", "PHOTO"))
                .body().get("id").asString();
        assertThat(status(user, "GET", path + "/documents/" + document + "/suggestions", null)).isEqualTo(409);
    }
}
