package com.assetcare;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpRequest;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

class ServiceApiTest extends ApiTestSupport {
    private static final byte[] PDF = "%PDF-1.7 report".getBytes();

    private Tokens owner;
    private Tokens provider;
    private String ws;
    private String asset;

    @BeforeEach
    void setUp() {
        owner = signUp("owner@example.com");
        provider = signUp("fixer@example.com");
        ws = personal(owner);
        asset = call("POST", "/workspaces/" + ws + "/assets", owner.access(),
                Map.of("name", "Generator", "serialNumber", "SN-1", "brand", "Acme"))
                .body().get("asset").get("id").asString();
    }

    private String personal(Tokens who) {
        return call("GET", "/workspaces", who.access(), null).body().get(0).get("id").asString();
    }

    private String path(String rest) {
        return "/workspaces/" + ws + "/assets/" + asset + rest;
    }

    private JsonNode get(Tokens who, String path) {
        var reply = call("GET", path, who.access(), null);
        assertThat(reply.status()).as(path).isEqualTo(200);
        return reply.body();
    }

    private JsonNode post(Tokens who, String path, Object body, int expected) {
        var reply = call("POST", path, who.access(), body);
        assertThat(reply.status()).as(path + " " + reply.raw()).isEqualTo(expected);
        return reply.body();
    }

    private String id(JsonNode node) {
        return node.get("id").asString();
    }

    private static String today() {
        return LocalDate.now(ZoneOffset.UTC).toString();
    }

    @Test
    void recurringMaintenanceMovesToTheNextDate() {
        var plan = post(owner, path("/maintenance-plans"), Map.of("title", "Oil", "kind", "DATE_RECURRING",
                "intervalDays", 90, "nextDueOn", "2020-01-01"), 201);
        assertThat(plan.get("due").asString()).isEqualTo("OVERDUE");
        assertThat(get(owner, "/workspaces/" + ws + "/maintenance")).hasSize(1);

        post(owner, path("/maintenance-plans/" + id(plan) + "/complete"),
                Map.of("cost", 500, "currency", "LKR"), 201);
        var next = get(owner, path("/maintenance-plans")).get(0);
        assertThat(next.get("nextDueOn").asString())
                .isEqualTo(LocalDate.now(ZoneOffset.UTC).plusDays(90).toString());
        assertThat(next.get("due").asString()).isEqualTo("NOT_DUE");
        post(owner, path("/maintenance-plans/" + id(plan) + "/miss"), Map.of(), 201);
        assertThat(get(owner, path("/maintenance-records")).valueStream().map(r -> r.get("status").asString()))
                .containsExactlyInAnyOrder("COMPLETED", "MISSED");
        post(owner, path("/maintenance-plans"), Map.of("title", "Bad", "kind", "DATE_RECURRING"), 400);
    }

    @Test
    void usageReadingsMakeMaintenanceDue() {
        var plan = post(owner, path("/maintenance-plans"), Map.of("title", "Service", "kind", "USAGE_BASED",
                "usageUnit", "Hours", "usageInterval", 250, "nextDueUsage", 250), 201);
        assertThat(post(owner, path("/maintenance-readings"), Map.of("unit", "hours", "value", 100), 201)).isEmpty();
        assertThat(post(owner, path("/maintenance-readings"), Map.of("unit", "hours", "value", 260), 201)).hasSize(1);
        post(owner, path("/maintenance-readings"), Map.of("unit", "hours", "value", 200), 400);
        post(owner, path("/maintenance-plans/" + id(plan) + "/complete"), Map.of("usageValue", 265), 201);
        var next = get(owner, path("/maintenance-plans")).get(0);
        assertThat(next.get("nextDueUsage").asDouble()).isEqualTo(515);
        assertThat(next.get("due").asString()).isEqualTo("NOT_DUE");
    }

    @Test
    void providerSeesOnlyWhatWasSharedAndTheOwnerApproves() {
        var repair = post(owner, path("/repairs"), Map.of("issue", "Will not start"), 201);
        var base = path("/repairs/" + id(repair));
        var battery = post(owner, path("/components"), Map.of("component", Map.of("name", "Battery")), 201).get(0);
        var invitation = id(post(owner, base + "/invitations",
                Map.of("providerEmail", "fixer@example.com", "share", List.of("brand", "components")), 201));
        post(owner, base + "/invitations", Map.of("providerEmail", "other@example.com"), 409);
        var job = "/service-jobs/" + invitation;

        // Nothing before acceptance, and never for anyone else.
        assertThat(call("GET", job, provider.access(), null).status()).isEqualTo(404);
        var stranger = signUp("other@example.com");
        post(stranger, job + "/accept", null, 404);
        var seen = post(provider, job + "/accept", null, 200);
        assertThat(seen.get("asset").get("brand").asString()).isEqualTo("Acme");
        assertThat(seen.get("asset").get("serialNumber").isNull()).isTrue();
        assertThat(seen.get("repairHistory").isNull()).isTrue();
        assertThat(call("GET", path(""), provider.access(), null).status()).isEqualTo(404);

        var done = Map.of("actions", "Replaced battery", "cost", Map.of("partsCost", 9000, "currency", "LKR"),
                "parts", List.of(Map.of("component", Map.of("name", "New battery"), "replacesId", id(battery))));
        post(provider, job + "/complete", done, 409);
        post(provider, job + "/diagnosis", Map.of("diagnosis", "Dead battery", "providerName", "Fix Ltd",
                "estimate", Map.of("partsCost", 9000, "currency", "LKR")), 200);
        post(provider, job + "/complete", done, 409);
        post(owner, base + "/approval", Map.of("approved", true), 200);
        assertThat(get(owner, path("")).get("status").asString()).isEqualTo("UNDER_REPAIR");
        assertThat(upload(job + "/documents", provider.access(), "r.pdf", PDF, Map.of("type", "SERVICE_REPORT"))
                .status()).isEqualTo(201);
        post(provider, job + "/complete", done, 204);

        // The job closes for the provider, and the owner reviews it.
        assertThat(call("GET", job, provider.access(), null).status()).isEqualTo(404);
        var submitted = get(owner, path("/repairs")).get(0);
        assertThat(submitted.get("verification").asString()).isEqualTo("PROVIDER_SUBMITTED");
        assertThat(get(owner, path("")).get("status").asString()).isEqualTo("ACTIVE");
        var approved = post(owner, base + "/review", Map.of("approved", true), 200);
        assertThat(approved.get("verification").asString()).isEqualTo("OWNER_APPROVED");
        assertThat(get(owner, path("/components")).valueStream().filter(c -> c.get("current").asBoolean())
                .map(c -> c.get("name").asString())).containsExactly("New battery");
        assertThat(get(owner, path("/documents")).get(0).get("recordId").asString()).isEqualTo(id(repair));

        // Editing what the provider submitted makes it the owner's claim again.
        var edited = call("PUT", base, owner.access(), Map.of("issue", "Will not start", "actions", "Other"));
        assertThat(edited.body().get("verification").asString()).isEqualTo("OWNER_REPORTED");
    }

    @Test
    void revokingEndsTheProvidersAccess() {
        var repair = post(owner, path("/repairs"), Map.of("issue", "Noise"), 201);
        var base = path("/repairs/" + id(repair));
        var invitation = id(post(owner, base + "/invitations", Map.of("providerEmail", "fixer@example.com"), 201));
        post(provider, "/service-jobs/" + invitation + "/accept", null, 200);
        post(owner, base + "/invitations/" + invitation + "/revoke", null, 204);
        assertThat(call("GET", "/service-jobs/" + invitation, provider.access(), null).status()).isEqualTo(404);
        assertThat(get(provider, "/service-jobs")).isEmpty();
        post(owner, base + "/status", Map.of("status", "COMPLETED"), 409);
    }

    @Test
    void serviceHistoryIsSharedOnTransferOnlyWhenChosenAndWithoutCosts() {
        var buyer = signUp("buyer@example.com");
        var other = personal(buyer);
        post(owner, path("/maintenance-records"), Map.of("title", "Clean", "status", "COMPLETED",
                "work", Map.of("cost", 700, "currency", "LKR", "notes", "secret")), 201);
        post(owner, path("/repairs"), Map.of("issue", "Leak", "partsCost", 50, "currency", "LKR"), 201);
        post(owner, path("/inspections"), Map.of("condition", "FAIR",
                "checklist", List.of(Map.of("item", "Casing", "passed", false))), 201);
        var part = post(owner, path("/components"), Map.of("component", Map.of("name", "Pump")), 201).get(0);
        assertThat(get(owner, path("")).get("condition").asString()).isEqualTo("FAIR");

        var transfer = id(post(owner, path("/transfers"), Map.of("recipientEmail", "buyer@example.com",
                "share", List.of("MAINTENANCE", "INSPECTION", "COMPONENT")), 201));
        post(buyer, "/transfers/" + transfer + "/accept", Map.of("workspaceId", other), 200);
        var mine = "/workspaces/" + other + "/assets/" + asset;

        var record = get(buyer, mine + "/maintenance-records").get(0);
        assertThat(record.get("cost").isNull()).isTrue();
        assertThat(record.get("notes").isNull()).isTrue();
        assertThat(get(buyer, mine + "/repairs")).isEmpty();
        var inspection = get(buyer, mine + "/inspections").get(0);
        assertThat(inspection.get("inspectorId").isNull()).isTrue();
        assertThat(inspection.get("checklist")).hasSize(1);
        var parts = post(buyer, mine + "/components",
                Map.of("component", Map.of("name", "New pump"), "replacesId", id(part)), 201);
        assertThat(parts.valueStream().filter(c -> c.get("current").asBoolean()).map(c -> c.get("name").asString()))
                .containsExactly("New pump");
        assertThat(get(buyer, mine + "/timeline").toString()).doesNotContain("Leak");
        var pdf = send(HttpRequest.newBuilder().GET(), mine + "/passport/export?format=pdf", buyer.access());
        assertThat(pdf.statusCode()).isEqualTo(200);
    }
}
