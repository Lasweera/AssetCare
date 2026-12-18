package com.assetcare;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpRequest;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

class TransferApiTest extends ApiTestSupport {
    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n', 1};
    private static final byte[] PDF = "%PDF-1.7 invoice".getBytes();

    private Tokens seller;
    private Tokens buyer;
    private String from;
    private String to;
    private String asset;

    @BeforeEach
    void setUp() {
        seller = signUp("seller@example.com");
        buyer = signUp("buyer@example.com");
        from = personal(seller);
        to = personal(buyer);
        asset = call("POST", "/workspaces/" + from + "/assets", seller.access(), Map.of(
                "name", "=Camera", "description", "kept under the stairs", "tags", List.of("mine"),
                "customFields", Map.of("pin", "1234"))).body().get("asset").get("id").asString();
    }

    private String personal(Tokens who) {
        return call("GET", "/workspaces", who.access(), null).body().get(0).get("id").asString();
    }

    private String path(String workspace, String rest) {
        return "/workspaces/" + workspace + "/assets/" + asset + rest;
    }

    private JsonNode get(Tokens who, String path) {
        var reply = call("GET", path, who.access(), null);
        assertThat(reply.status()).isEqualTo(200);
        return reply.body();
    }

    private Reply offer(String... share) {
        return call("POST", path(from, "/transfers"), seller.access(),
                Map.of("recipientEmail", "buyer@example.com", "share", List.of(share)));
    }

    private void accept(String transferId) {
        assertThat(call("POST", "/transfers/" + transferId + "/accept", buyer.access(), Map.of("workspaceId", to))
                .status()).isEqualTo(200);
    }

    private void addRecords() {
        assertThat(call("POST", path(from, "/purchases"), seller.access(), Map.of(
                "price", 1000, "currency", "LKR", "vendor", "Shop", "paymentRef", "CARD-9", "notes", "secret"))
                .status()).isEqualTo(201);
        assertThat(call("POST", path(from, "/warranties"), seller.access(), Map.of(
                "name", "Maker warranty", "type", "MANUFACTURER",
                "endsOn", LocalDate.now().plusDays(10).toString())).status()).isEqualTo(201);
        assertThat(upload(path(from, "/documents"), seller.access(), "front.png", PNG, Map.of("type", "PHOTO"))
                .status()).isEqualTo(201);
        assertThat(upload(path(from, "/documents"), seller.access(), "invoice.pdf", PDF, Map.of("type", "INVOICE"))
                .status()).isEqualTo(201);
    }

    @Test
    void movesTheAssetAndSharesOnlyWhatWasChosen() {
        addRecords();
        var documents = get(seller, path(from, "/documents"));
        var photo = documents.valueStream().filter(d -> d.get("type").asString().equals("PHOTO"))
                .findFirst().orElseThrow().get("id").asString();
        var invoice = documents.valueStream().filter(d -> d.get("type").asString().equals("INVOICE"))
                .findFirst().orElseThrow().get("id").asString();
        var code = get(seller, path(from, "/qr-codes"));
        assertThat(code).isEmpty();
        var url = call("POST", path(from, "/qr-codes"), seller.access(),
                Map.of("publicView", true, "publicFields", List.of("name", "warranty"))).body().get("url").asString();
        var token = url.substring(url.lastIndexOf('/') + 1);
        assertThat(get(seller, "/public/passports/" + token).get("warranty").asString()).startsWith("Active");

        var transfer = offer("PURCHASE", "WARRANTY", "PHOTO");
        assertThat(transfer.status()).isEqualTo(201);
        assertThat(get(buyer, "/transfers")).hasSize(1);
        accept(transfer.body().get("id").asString());

        // The seller loses access, and the public page goes private.
        assertThat(call("GET", path(from, ""), seller.access(), null).status()).isEqualTo(404);
        assertThat(call("GET", "/public/passports/" + token, null, null).status()).isEqualTo(404);
        assertThat(get(buyer, "/qr/" + token).get("workspaceId").asString()).isEqualTo(to);

        var moved = get(buyer, path(to, ""));
        assertThat(moved.get("description").isNull()).isTrue();
        assertThat(moved.get("customFields").isNull()).isTrue();
        assertThat(moved.get("tags")).isEmpty();

        var purchase = get(buyer, path(to, "/purchases")).get(0);
        assertThat(purchase.get("fromPreviousOwner").asBoolean()).isTrue();
        assertThat(purchase.get("vendor").asString()).isEqualTo("Shop");
        assertThat(purchase.get("paymentRef").isNull()).isTrue();
        assertThat(purchase.get("notes").isNull()).isTrue();
        assertThat(get(buyer, path(to, "/warranties"))).hasSize(1);
        assertThat(get(buyer, "/workspaces/" + to + "/warranties/expiring?days=30")).hasSize(1);
        assertThat(get(buyer, "/workspaces/" + to + "/warranties/expiring?days=5")).isEmpty();

        assertThat(get(buyer, path(to, "/documents"))).hasSize(1);
        assertThat(send(HttpRequest.newBuilder().GET(), path(to, "/documents/" + photo + "/download"),
                buyer.access()).statusCode()).isEqualTo(200);
        assertThat(send(HttpRequest.newBuilder().GET(), path(to, "/documents/" + invoice + "/download"),
                buyer.access()).statusCode()).isEqualTo(404);
        // Shared records are read only.
        var warranty = get(buyer, path(to, "/warranties")).get(0).get("id").asString();
        assertThat(call("PUT", path(to, "/warranties/" + warranty), buyer.access(),
                Map.of("name", "Edited", "type", "PARTS")).status()).isEqualTo(404);

        var passport = get(buyer, path(to, "/passport"));
        assertThat(passport.get("ownership")).hasSize(2);
        assertThat(passport.toString()).doesNotContain("seller@example.com", "CARD-9", "invoice.pdf", "1234");
    }

    @Test
    void sharesNothingUnlessAsked() {
        addRecords();
        accept(offer().body().get("id").asString());
        assertThat(get(buyer, path(to, "/purchases"))).isEmpty();
        assertThat(get(buyer, path(to, "/warranties"))).isEmpty();
        assertThat(get(buyer, path(to, "/documents"))).isEmpty();
        var events = get(buyer, path(to, "/timeline")).get("items");
        assertThat(events.valueStream().map(e -> e.get("type").asString()))
                .containsExactlyInAnyOrder("asset.registered", "ownership.transferred");
    }

    @Test
    void onlyTheRecipientCanAcceptAndOnlyOnce() {
        var id = offer().body().get("id").asString();
        assertThat(offer().status()).isEqualTo(409);
        var other = signUp("other@example.com");
        assertThat(get(other, "/transfers")).isEmpty();
        assertThat(call("POST", "/transfers/" + id + "/accept", other.access(),
                Map.of("workspaceId", personal(other))).status()).isEqualTo(404);
        // Not into a workspace the recipient does not belong to.
        assertThat(call("POST", "/transfers/" + id + "/accept", buyer.access(),
                Map.of("workspaceId", personal(other))).status()).isEqualTo(404);
        accept(id);
        assertThat(call("POST", "/transfers/" + id + "/accept", buyer.access(), Map.of("workspaceId", to)).status())
                .isEqualTo(404);
    }

    @Test
    void canBeCancelledOrRejected() {
        var first = offer().body().get("id").asString();
        assertThat(call("POST", path(from, "/transfers/" + first + "/cancel"), seller.access(), null).status())
                .isEqualTo(204);
        assertThat(call("POST", "/transfers/" + first + "/accept", buyer.access(), Map.of("workspaceId", to))
                .status()).isEqualTo(404);
        var second = offer().body().get("id").asString();
        assertThat(call("POST", "/transfers/" + second + "/reject", buyer.access(), null).status()).isEqualTo(204);
        assertThat(get(seller, path(from, "/transfers")).valueStream().map(t -> t.get("status").asString()))
                .containsExactly("REJECTED", "CANCELLED");
        assertThat(get(seller, path(from, "")).get("id").asString()).isEqualTo(asset);
    }

    @Test
    void recordsWarrantyClaimsAndRejectsBadDates() {
        assertThat(call("POST", path(from, "/warranties"), seller.access(), Map.of(
                "name", "Bad", "type", "PARTS", "startsOn", "2026-05-01", "endsOn", "2026-01-01")).status())
                .isEqualTo(400);
        var warranty = call("POST", path(from, "/warranties"), seller.access(),
                Map.of("name", "Parts", "type", "PARTS", "endsOn", "2020-01-01")).body();
        assertThat(warranty.get("state").asString()).isEqualTo("EXPIRED");
        var claims = path(from, "/warranties/" + warranty.get("id").asString() + "/claims");
        var claim = call("POST", claims, seller.access(),
                Map.of("submittedOn", "2019-06-01", "reason", "Broken shutter"));
        assertThat(claim.status()).isEqualTo(201);
        assertThat(call("PUT", claims + "/" + claim.body().get("id").asString(), seller.access(),
                Map.of("submittedOn", "2019-06-01", "reason", "Broken shutter", "status", "RESOLVED")).status())
                .isEqualTo(200);
        assertThat(get(seller, claims).get(0).get("status").asString()).isEqualTo("RESOLVED");
    }

    @Test
    void exportsThePassport() {
        addRecords();
        call("POST", path(from, "/warranties"), seller.access(),
                Map.of("name", "වගකීම " + "long ".repeat(30), "type", "RETAILER"));
        assertThat(get(seller, path(from, "/passport")).get("format").asString()).isEqualTo("assetcare.passport");

        var pdf = send(HttpRequest.newBuilder().GET(), path(from, "/passport/export?format=pdf"), seller.access());
        assertThat(pdf.statusCode()).isEqualTo(200);
        assertThat(new String(pdf.body(), 0, 5)).isEqualTo("%PDF-");
        var csv = send(HttpRequest.newBuilder().GET(), path(from, "/passport/export?format=csv"), seller.access());
        assertThat(new String(csv.body(), StandardCharsets.UTF_8)).startsWith("occurred_at,type,summary");
        var json = send(HttpRequest.newBuilder().GET(), path(from, "/passport/export"), seller.access());
        assertThat(json.statusCode()).isEqualTo(200);
        assertThat(json.headers().firstValue("content-disposition").orElseThrow()).contains("passport-AC-");
        assertThat(call("GET", path(from, "/passport/export?format=xml"), seller.access(), null).status())
                .isEqualTo(400);
        assertThat(call("GET", path(from, "/passport"), buyer.access(), null).status()).isEqualTo(404);
    }
}
