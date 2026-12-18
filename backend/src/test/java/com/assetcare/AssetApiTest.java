package com.assetcare;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpRequest;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

class AssetApiTest extends ApiTestSupport {
    private static final byte[] PDF = "%PDF-1.7 receipt".getBytes();

    private Tokens owner;
    private String workspace;

    @BeforeEach
    void setUp() {
        owner = signUp("owner@example.com");
        workspace = createWorkspace(owner);
    }

    private String createWorkspace(Tokens who) {
        return call("POST", "/workspaces", who.access(), Map.of("name", "Studio", "type", "BUSINESS"))
                .body().get("id").asString();
    }

    private String assets() {
        return "/workspaces/" + workspace + "/assets";
    }

    private JsonNode register(Map<String, Object> details) {
        var reply = call("POST", assets(), owner.access(), details);
        assertThat(reply.status()).isEqualTo(201);
        return reply.body();
    }

    private String camera() {
        return register(Map.of("name", "Camera", "brand", "Canon", "serialNumber", "SN-1"))
                .get("asset").get("id").asString();
    }

    private Tokens join(String email, String role) {
        var member = signUp(email);
        call("POST", "/workspaces/" + workspace + "/invitations", owner.access(), Map.of("email", email, "role", role));
        assertThat(call("POST", "/invitations/accept", member.access(), Map.of("token", mailedToken(email))).status())
                .isEqualTo(204);
        return member;
    }

    private long total(String query) {
        return call("GET", assets() + query, owner.access(), null).body().get("total").asLong();
    }

    @Test
    void registersSearchesAndWarnsAboutDuplicateSerials() {
        var categories = call("GET", "/workspaces/" + workspace + "/categories", owner.access(), null).body();
        var electronics = categories.valueStream()
                .filter(c -> c.get("name").asString().equals("Electronics"))
                .findFirst().orElseThrow().get("id").asString();
        var cameras = categories.valueStream()
                .filter(c -> c.get("name").asString().equals("Cameras"))
                .findFirst().orElseThrow().get("id").asString();

        var first = register(Map.of("name", "Camera", "brand", "Canon", "serialNumber", "SN-1",
                "categoryId", cameras, "tags", List.of("studio")));
        assertThat(first.get("duplicateSerialNumber").asBoolean()).isFalse();
        assertThat(first.get("asset").get("publicCode").asString()).matches("AC(-[0-9A-Z]{4}){3}");
        assertThat(register(Map.of("name", "100% Lens", "serialNumber", "sn-1"))
                .get("duplicateSerialNumber").asBoolean()).isTrue();

        assertThat(total("")).isEqualTo(2);
        assertThat(total("?q=canon")).isEqualTo(1);
        assertThat(total("?q=%25")).isEqualTo(1);
        assertThat(total("?q=_")).isEqualTo(0);
        assertThat(total("?categoryId=" + electronics)).isEqualTo(1);
        assertThat(call("GET", assets() + "?size=1000", owner.access(), null).status()).isEqualTo(400);
    }

    @Test
    void rejectsStaleUpdatesAndRecordsTheTimeline() {
        var id = camera();
        var version = call("GET", assets() + "/" + id, owner.access(), null).body().get("version").asInt();
        var change = Map.of("name", "Camera", "status", "UNDER_REPAIR", "version", version);

        assertThat(call("PUT", assets() + "/" + id, owner.access(), change).status()).isEqualTo(200);
        assertThat(call("PUT", assets() + "/" + id, owner.access(), change).status()).isEqualTo(409);
        assertThat(call("PUT", assets() + "/" + id, owner.access(),
                Map.of("name", "Camera", "status", "TRANSFERRED", "version", version + 1)).status()).isEqualTo(400);

        var events = call("GET", assets() + "/" + id + "/timeline", owner.access(), null).body().get("items");
        assertThat(events.valueStream().map(e -> e.get("type").asString()))
                .contains("asset.registered", "asset.status_changed", "asset.updated");
    }

    @Test
    void archivesInsteadOfDeleting() {
        var id = camera();
        var member = join("member@example.com", "MEMBER");
        assertThat(call("DELETE", assets() + "/" + id, member.access(), null).status()).isEqualTo(403);
        assertThat(call("DELETE", assets() + "/" + id, owner.access(), null).status()).isEqualTo(204);
        assertThat(total("")).isZero();
        assertThat(total("?archived=true")).isEqualTo(1);
        assertThat(call("POST", assets() + "/" + id + "/purchases", owner.access(), Map.of()).status())
                .isEqualTo(409);
        assertThat(call("POST", assets() + "/" + id + "/restore", owner.access(), null).status()).isEqualTo(204);
        assertThat(total("")).isEqualTo(1);
    }

    @Test
    void keepsAssetsInsideTheirWorkspace() {
        var id = camera();
        var outsider = signUp("outsider@example.com");
        var theirs = createWorkspace(outsider);
        var staff = join("staff@example.com", "STAFF");

        for (var path : new String[] {"", "/timeline", "/purchases", "/documents", "/qr-codes"}) {
            // Not a member.
            assertThat(call("GET", assets() + "/" + id + path, outsider.access(), null).status()).isEqualTo(404);
            // A member of another workspace, using this asset's id there.
            assertThat(call("GET", "/workspaces/" + theirs + "/assets/" + id + path, outsider.access(), null)
                    .status()).isEqualTo(404);
            assertThat(call("GET", assets() + "/" + id + path, staff.access(), null).status()).isEqualTo(403);
        }
    }

    @Test
    void recordsPurchases() {
        var path = assets() + "/" + camera() + "/purchases";
        assertThat(call("POST", path, owner.access(), Map.of("price", 100)).status()).isEqualTo(400);
        var created = call("POST", path, owner.access(),
                Map.of("price", 250000.50, "currency", "LKR", "purchasedOn", "2025-03-01"));
        assertThat(created.status()).isEqualTo(201);
        assertThat(call("PUT", path + "/" + created.body().get("id").asString(), owner.access(),
                Map.of("price", 240000, "currency", "LKR")).status()).isEqualTo(200);
        assertThat(call("GET", path, owner.access(), null).body()).hasSize(1);
    }

    @Test
    void storesDocumentsPrivatelyAndChecksTheirContent() {
        var path = assets() + "/" + camera() + "/documents";
        assertThat(upload(path, owner.access(), "fake.pdf", "<script>".getBytes(), Map.of("type", "RECEIPT")).status())
                .isEqualTo(400);

        var created = upload(path, owner.access(), "../../receipt.pdf", PDF, Map.of("type", "RECEIPT"));
        assertThat(created.status()).isEqualTo(201);
        assertThat(created.body().get("title").asString()).isEqualTo("receipt.pdf");
        var id = created.body().get("id").asString();
        assertThat(upload(path + "/" + id + "/versions", owner.access(), "v2.pdf", PDF, Map.of()).body()
                .get("version").asInt()).isEqualTo(2);

        var download = send(HttpRequest.newBuilder().GET(), path + "/" + id + "/download?version=1", owner.access());
        assertThat(download.body()).isEqualTo(PDF);
        assertThat(download.headers().firstValue("content-disposition").orElseThrow()).startsWith("attachment");

        var outsider = signUp("outsider@example.com");
        assertThat(send(HttpRequest.newBuilder().GET(), path + "/" + id + "/download", outsider.access())
                .statusCode()).isEqualTo(404);
        assertThat(send(HttpRequest.newBuilder().GET(), path + "/" + id + "/download", null).statusCode())
                .isEqualTo(401);

        assertThat(call("DELETE", path + "/" + id, owner.access(), null).status()).isEqualTo(204);
        assertThat(call("GET", path, owner.access(), null).body()).isEmpty();
        assertThat(send(HttpRequest.newBuilder().GET(), path + "/" + id + "/download", owner.access())
                .statusCode()).isEqualTo(404);
    }

    @Test
    void rejectsOversizedFiles() {
        var path = assets() + "/" + camera() + "/documents";
        var large = new byte[10 * 1024 * 1024 + 1];
        System.arraycopy(PDF, 0, large, 0, PDF.length);
        assertThat(upload(path, owner.access(), "big.pdf", large, Map.of("type", "MANUAL")).status())
                .isEqualTo(413);
    }

    @Test
    void sharesOnlyApprovedFieldsAndCanRevoke() {
        var id = camera();
        var path = assets() + "/" + id + "/qr-codes";
        var member = join("member@example.com", "MEMBER");
        var shared = Map.of("publicView", true, "publicFields", List.of("name"));
        assertThat(call("POST", path, member.access(), shared).status()).isEqualTo(403);
        assertThat(call("POST", path, owner.access(),
                Map.of("publicView", true, "publicFields", List.of("serialNumber"))).status()).isEqualTo(400);

        var code = call("POST", path, owner.access(), shared).body();
        var url = code.get("url").asString();
        var token = url.substring(url.lastIndexOf('/') + 1);
        var passport = call("GET", "/public/passports/" + token, null, null);
        assertThat(passport.status()).isEqualTo(200);
        assertThat(passport.body().get("name").asString()).isEqualTo("Camera");
        assertThat(passport.body().has("brand")).isFalse();
        assertThat(passport.body().has("serialNumber")).isFalse();

        assertThat(call("GET", "/qr/" + token, owner.access(), null).body().get("assetId").asString())
                .isEqualTo(id);
        assertThat(call("GET", "/qr/" + token, signUp("x@example.com").access(), null).status()).isEqualTo(404);

        var image = send(HttpRequest.newBuilder().GET(), path + "/" + code.get("id").asString() + "/image",
                owner.access());
        assertThat(image.statusCode()).isEqualTo(200);
        assertThat(image.body()).startsWith(0x89, 'P', 'N', 'G');

        assertThat(call("DELETE", path + "/" + code.get("id").asString(), owner.access(), null).status())
                .isEqualTo(204);
        assertThat(call("GET", "/public/passports/" + token, null, null).status()).isEqualTo(404);
    }
}
