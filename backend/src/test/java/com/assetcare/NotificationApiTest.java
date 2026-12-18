package com.assetcare;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.verify;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.test.context.TestPropertySource;
import tools.jackson.databind.JsonNode;

@TestPropertySource(properties = "app.notification-mail-ms=200")
class NotificationApiTest extends ApiTestSupport {
    private Tokens owner;
    private String ws;
    private String base;

    @BeforeEach
    void setUp() {
        owner = signUp("owner@example.com");
        ws = call("GET", "/workspaces", owner.access(), null).body().get(0).get("id").asString();
        base = "/workspaces/" + ws;
    }

    private JsonNode ok(String method, String path, Object body) {
        var reply = call(method, path, owner.access(), body);
        assertThat(reply.status()).as(path + " " + reply.raw().body()).isBetween(200, 299);
        return reply.body();
    }

    private String asset(String name) {
        return ok("POST", base + "/assets", Map.of("name", name)).get("asset").get("id").asString();
    }

    @Test
    void remindsOnceAboutAWarrantyAndSendsMail() throws Exception {
        var id = asset("Fridge");
        ok("POST", base + "/assets/" + id + "/warranties", Map.of("name", "Maker", "type", "MANUFACTURER",
                "endsOn", LocalDate.now().plusDays(10).toString()));
        ok("POST", "/notifications/refresh", null);
        ok("POST", "/notifications/refresh", null);
        var inbox = ok("GET", "/notifications", null);
        assertThat(inbox.get("unread").asInt()).isEqualTo(1);
        var first = inbox.get("items").get(0);
        assertThat(first.get("body").asString()).contains("Fridge");
        Thread.sleep(1000);
        verify(mail, atLeastOnce()).send(any(SimpleMailMessage.class));
        ok("POST", "/notifications/" + first.get("id").asString() + "/read", null);
        assertThat(ok("GET", "/notifications", null).get("unread").asInt()).isZero();
        var other = signUp("other@example.com");
        assertThat(call("GET", "/notifications", other.access(), null).body().get("items")).isEmpty();
        assertThat(call("POST", "/notifications/" + first.get("id").asString() + "/read", other.access(), null)
                .status()).isEqualTo(404);
    }

    @Test
    void honoursSettings() {
        var settings = ok("GET", "/notification-settings", null);
        assertThat(settings.get("categories")).hasSize(7);
        ok("PUT", "/notification-settings", Map.of("remindDaysBefore", 5, "mutedWorkspaces", List.of(),
                "categories", List.of()));
        var id = asset("Van");
        ok("POST", base + "/assets/" + id + "/warranties", Map.of("name", "Maker", "type", "MANUFACTURER",
                "endsOn", LocalDate.now().plusDays(20).toString()));
        ok("POST", "/notifications/refresh", null);
        assertThat(ok("GET", "/notifications", null).get("items")).isEmpty();
    }

    @Test
    void filtersSearchesAndPrints() {
        var covered = asset("Printer");
        asset("Chair");
        ok("POST", base + "/assets/" + covered + "/warranties", Map.of("name", "Maker", "type", "MANUFACTURER",
                "endsOn", LocalDate.now().plusDays(100).toString()));
        ok("POST", base + "/assets/" + covered + "/purchases", Map.of("price", 500, "currency", "LKR",
                "purchasedOn", "2026-01-10"));
        assertThat(ok("GET", base + "/assets?warranty=active", null).get("items")).hasSize(1);
        assertThat(ok("GET", base + "/assets?warranty=none", null).get("items")).hasSize(1);
        assertThat(ok("GET", base + "/assets?priceMin=100&purchasedFrom=2026-01-01", null).get("items")).hasSize(1);
        assertThat(ok("GET", base + "/assets?priceMin=1000", null).get("items")).isEmpty();
        ok("POST", base + "/saved-filters", Map.of("name", "Covered", "query", "warranty=active"));
        assertThat(ok("GET", base + "/saved-filters", null)).hasSize(1);
        assertThat(ok("GET", base + "/documents?q=nothing", null)).isEmpty();
        assertThat(ok("GET", base + "/documents", null)).isEmpty();
        assertThat(ok("GET", base + "/assets/" + covered + "/maintenance-suggestions", null)).isNotEmpty();

        var labels = send(java.net.http.HttpRequest.newBuilder()
                .header("Content-Type", "application/json")
                .POST(java.net.http.HttpRequest.BodyPublishers.ofString("{\"assetIds\":[\"" + covered + "\"]}")),
                base + "/labels", owner.access());
        assertThat(labels.statusCode()).isEqualTo(200);
        assertThat(new String(labels.body(), 0, 5)).isEqualTo("%PDF-");
        var report = send(java.net.http.HttpRequest.newBuilder().GET(),
                base + "/assets/" + covered + "/passport/export?format=condition", owner.access());
        assertThat(report.statusCode()).isEqualTo(200);

        var imported = upload(base + "/assets/import?mapping=Item%3Dname", owner.access(), "a.csv",
                "Item,barcode\nLamp,12345\n".getBytes(), Map.of());
        assertThat(imported.status()).isEqualTo(200);
        assertThat(ok("GET", base + "/assets?q=12345", null).get("items")).hasSize(1);
    }
}
