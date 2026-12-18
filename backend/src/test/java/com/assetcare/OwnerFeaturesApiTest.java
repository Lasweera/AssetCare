package com.assetcare;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpRequest;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Preferences, consent, public history, a previous owner's access, stored files and download links. */
class OwnerFeaturesApiTest extends ApiTestSupport {
    private String workspaceOf(String token) {
        return call("GET", "/workspaces", token, null).body().get(0).get("id").asString();
    }

    @Test
    void preferencesAndConsentAreRemembered() {
        var user = signUp("prefs@example.test").access();
        var workspace = workspaceOf(user);
        var updated = call("PATCH", "/users/me", user, Map.of("theme", "DARK", "dateFormat", "DMY",
                "largeText", true, "defaultWorkspaceId", workspace)).body();
        assertThat(updated.get("theme").asString()).isEqualTo("DARK");
        assertThat(updated.get("largeText").asBoolean()).isTrue();
        assertThat(updated.get("defaultWorkspaceId").asString()).isEqualTo(workspace);

        var other = signUp("other@example.test").access();
        assertThat(call("PATCH", "/users/me", other, Map.of("defaultWorkspaceId", workspace)).status()).isEqualTo(404);

        assertThat(call("GET", "/users/me/consents", user, null).body().get(0).get("granted").asBoolean()).isFalse();
        call("PUT", "/users/me/consents/PUSH_NOTIFICATIONS", user, Map.of("granted", true));
        call("PUT", "/users/me/consents/PUSH_NOTIFICATIONS", user, Map.of("granted", false));
        assertThat(call("GET", "/users/me/consents", user, null).body().get(0).get("granted").asBoolean()).isFalse();
        assertThat(call("GET", "/users/me/export", user, null).body().get("consents")).hasSize(2);
        assertThat(call("PUT", "/users/me/consents/OTHER", user, Map.of("granted", true)).status()).isEqualTo(404);
    }

    @Test
    void historyIsPublicOnlyWhenChosenAndAPreviousOwnerKeepsTheirRecords() throws Exception {
        var seller = signUp("seller@example.test").access();
        var from = workspaceOf(seller);
        var base = "/workspaces/" + from + "/assets";
        var asset = call("POST", base, seller, Map.of("name", "Seller's bike")).body().get("asset").get("id").asString();
        call("POST", base + "/" + asset + "/inspections", seller, Map.of("observations", "private words", "condition", "GOOD"));
        call("POST", base + "/" + asset + "/warranties", seller,
                Map.of("name", "Maker", "type", "MANUFACTURER", "endsOn", LocalDate.now().plusYears(1).toString()));
        var secret = "%PDF-1.4 very secret invoice".getBytes(StandardCharsets.US_ASCII);
        var documents = base + "/" + asset + "/documents";
        var document = upload(documents, seller, "invoice.pdf", secret, Map.of("type", "INVOICE")).body()
                .get("id").asString();

        // Stored encrypted.
        try (var files = Files.list(Path.of("target/test-uploads"))) {
            assertThat(files.map(f -> {
                try {
                    return new String(Files.readAllBytes(f), StandardCharsets.ISO_8859_1);
                } catch (java.io.IOException e) {
                    throw new java.io.UncheckedIOException(e);
                }
            })).noneMatch(text -> text.contains("very secret invoice"));
        }

        // A short-lived link needs no sign-in, and a made-up one does not work.
        var url = call("GET", documents + "/" + document + "/link", seller, null).body().get("url").asString()
                .substring("/api/v1".length());
        assertThat(send(HttpRequest.newBuilder(), url, null).body()).isEqualTo(secret);
        assertThat(send(HttpRequest.newBuilder(), url.substring(0, url.length() - 2) + "xx", null).statusCode())
                .isEqualTo(404);

        var code = call("POST", base + "/" + asset + "/qr-codes", seller,
                Map.of("publicView", true, "publicFields", List.of("name", "history"))).body().get("url").asString();
        var passport = call("GET", "/public/passports/" + code.substring(code.lastIndexOf('/') + 1), null, null);
        assertThat(passport.body().get("history")).hasSize(1);
        assertThat(passport.raw().body()).doesNotContain("private words");

        var buyer = signUp("buyer@example.test").access();
        var to = workspaceOf(buyer);
        var transfer = call("POST", base + "/" + asset + "/transfers", seller,
                Map.of("recipientEmail", "buyer@example.test", "share", List.of())).body().get("id").asString();
        assertThat(call("POST", "/transfers/" + transfer + "/accept", buyer, Map.of("workspaceId", to)).status())
                .isEqualTo(200);
        call("PATCH", "/workspaces/" + to + "/assets/" + asset, buyer, Map.of("name", "Buyer's bike", "version", 1));

        var past = "/workspaces/" + from + "/past-assets";
        assertThat(call("GET", past, seller, null).body().get(0).get("name").asString()).isEqualTo("Seller's bike");
        var records = call("GET", past + "/" + asset, seller, null).body();
        assertThat(records.get("warranties")).hasSize(1);
        assertThat(records.get("documents")).hasSize(1);
        assertThat(send(HttpRequest.newBuilder(), past + "/" + asset + "/documents/" + document + "/download", seller)
                .body()).isEqualTo(secret);
        assertThat(call("GET", base + "/" + asset, seller, null).status()).isEqualTo(404);
        // Nobody else gains anything from this route.
        assertThat(call("GET", past + "/" + asset, buyer, null).status()).isEqualTo(404);
        assertThat(call("GET", "/workspaces/" + to + "/past-assets/" + asset, buyer, null).status()).isEqualTo(404);
    }

    @Test
    void reportsComeAsATablePdf() {
        var user = signUp("report@example.test").access();
        var base = "/workspaces/" + workspaceOf(user);
        call("POST", base + "/assets", user, Map.of("name", "ශීතකරණය"));
        var pdf = send(HttpRequest.newBuilder(), base + "/reports/register?format=pdf", user);
        assertThat(pdf.statusCode()).isEqualTo(200);
        assertThat(new String(pdf.body(), 0, 5, StandardCharsets.US_ASCII)).isEqualTo("%PDF-");
    }
}
