package com.assetcare;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpRequest;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

class BusinessApiTest extends ApiTestSupport {
    private Tokens boss;
    private Tokens staff;
    private String ws;
    private String base;
    private String asset;
    private String shop;
    private String store;
    private String staffMember;

    @BeforeEach
    void setUp() {
        boss = signUp("boss@example.com");
        staff = signUp("staff@example.com");
        ws = id(post(boss, "/workspaces", Map.of("name", "Studio", "type", "BUSINESS"), 201));
        base = "/workspaces/" + ws;
        post(boss, base + "/invitations", Map.of("email", "staff@example.com", "role", "STAFF"), 201);
        post(staff, "/invitations/accept", Map.of("token", mailedToken("staff@example.com")), 204);
        staffMember = get(boss, base + "/employees").valueStream()
                .filter(e -> e.get("email").asString().equals("staff@example.com"))
                .findFirst().orElseThrow().get("memberId").asString();
        shop = id(post(boss, base + "/locations", Map.of("name", "Shop"), 201));
        store = id(post(boss, base + "/locations", Map.of("name", "Store"), 201));
        asset = post(boss, base + "/assets", Map.of("name", "Camera"), 201).get("asset").get("id").asString();
    }

    private String id(JsonNode node) {
        return node.get("id").asString();
    }

    private JsonNode get(Tokens who, String path) {
        var reply = call("GET", path, who.access(), null);
        assertThat(reply.status()).as(path + " " + reply.raw()).isEqualTo(200);
        return reply.body();
    }

    private JsonNode post(Tokens who, String path, Object body, int expected) {
        var reply = call("POST", path, who.access(), body);
        assertThat(reply.status()).as(path + " " + reply.raw()).isEqualTo(expected);
        return reply.body();
    }

    private String item(String rest) {
        return base + "/assets/" + asset + rest;
    }

    @Test
    void staffSeeOnlyWhatTheyHoldAndCanReportDamage() {
        assertThat(get(staff, base + "/my-assets")).isEmpty();
        post(staff, item("/assignments"), Map.of("memberId", staffMember), 403);
        post(boss, item("/assignments"), Map.of("memberId", staffMember), 201);
        post(boss, item("/assignments"), Map.of("memberId", staffMember), 409);
        assertThat(get(staff, base + "/my-assets")).hasSize(1);
        assertThat(call("GET", base + "/assets", staff.access(), null).status()).isEqualTo(403);
        assertThat(call("DELETE", base + "/members/" + staffMember, boss.access(), null).status()).isEqualTo(409);

        post(staff, base + "/my-assets/" + asset + "/damage", Map.of("issue", "Cracked lens"), 201);
        assertThat(get(boss, base + "/repairs")).hasSize(1);
        post(boss, item("/assignments/return"), Map.of("condition", "DAMAGED"), 204);
        assertThat(get(boss, item("")).get("status").asString()).isEqualTo("DAMAGED");
        assertThat(get(boss, item("/assignments")).get(0).get("returnCondition").asString()).isEqualTo("DAMAGED");

        // Suspension cuts off access at once.
        assertThat(call("PUT", base + "/employees/" + staffMember, boss.access(), Map.of("suspended", true))
                .status()).isEqualTo(204);
        assertThat(call("GET", base + "/my-assets", staff.access(), null).status()).isEqualTo(404);
    }

    @Test
    void movesByNonApproversWaitForApproval() {
        post(boss, item("/movements"), Map.of("toLocationId", shop), 201);
        assertThat(call("PUT", base + "/employees/" + staffMember, boss.access(), Map.of("suspended", false))
                .status()).isEqualTo(204);
        assertThat(call("PATCH", base + "/members/" + staffMember, boss.access(), Map.of("role", "MANAGER"))
                .status()).isEqualTo(204);
        var request = post(staff, item("/movements"), Map.of("toLocationId", store), 201);
        assertThat(request.get("status").asString()).isEqualTo("PENDING");
        assertThat(get(boss, item("")).get("locationId").asString()).isEqualTo(shop);
        post(staff, base + "/movements/" + id(request) + "/decision", Map.of("approved", true), 403);
        post(boss, base + "/movements/" + id(request) + "/decision", Map.of("approved", true), 204);
        assertThat(get(boss, item("")).get("locationId").asString()).isEqualTo(store);
        assertThat(get(boss, item("/movements"))).hasSize(2);
        assertThat(call("DELETE", base + "/locations/" + store, boss.access(), null).status()).isEqualTo(409);
    }

    @Test
    void auditsFindMissingAndMisplacedAssets() {
        post(boss, item("/movements"), Map.of("toLocationId", shop), 201);
        var other = post(boss, base + "/assets", Map.of("name", "Tripod"), 201).get("asset").get("id").asString();
        var audit = id(post(boss, base + "/audits", Map.of("name", "Year end"), 201));
        var path = base + "/audits/" + audit;
        post(boss, path + "/verify", Map.of("assetId", asset, "foundLocationId", store, "condition", "GOOD"), 200);
        var done = post(boss, path + "/complete", null, 200);
        assertThat(done.get("audit").get("discrepancies").asInt()).isEqualTo(2);
        post(boss, path + "/verify", Map.of("assetId", other), 409);
        for (var row : done.get("items")) {
            var missing = row.get("discrepancy").asString().equals("MISSING");
            post(boss, path + "/items/" + id(row) + "/resolve", Map.of(
                    "action", missing ? "MARK_LOST" : "MOVE_TO_FOUND", "resolution", "Checked"), 200);
        }
        assertThat(get(boss, item("")).get("locationId").asString()).isEqualTo(store);
        assertThat(get(boss, base + "/assets/" + other).get("status").asString()).isEqualTo("LOST");
    }

    @Test
    void importsAllRowsOrNoneAndReports() {
        var bad = "Name,Location,Status\nLaptop,Shop,ACTIVE\nPrinter,Nowhere,ACTIVE\n".getBytes();
        var rejected = upload(base + "/assets/import", boss.access(), "a.csv", bad, Map.of());
        assertThat(rejected.body().get("imported").asInt()).isZero();
        assertThat(rejected.body().get("errors").get(0).get("row").asInt()).isEqualTo(3);
        var good = "Name,Location,Tags,Colour\n=Laptop,shop,it;loan,red\n".getBytes();
        var accepted = upload(base + "/assets/import", boss.access(), "a.csv", good, Map.of());
        assertThat(accepted.body().get("imported").asInt()).as(accepted.body().toString()).isEqualTo(1);
        assertThat(accepted.body().get("ignoredColumns").get(0).asString()).isEqualTo("Colour");

        post(boss, item("/purchases"), Map.of("price", 1000, "currency", "LKR"), 201);
        var repair = id(post(boss, item("/repairs"), Map.of("issue", "Fix", "partsCost", 250, "currency", "LKR"), 201));
        for (var status : new String[] {"IN_PROGRESS", "COMPLETED"}) {
            post(boss, item("/repairs/" + repair + "/status"), Map.of("status", status), 200);
        }
        var cost = get(boss, base + "/reports/cost-of-ownership").get("rows");
        assertThat(cost).hasSize(1);
        assertThat(Double.parseDouble(cost.get(0).get(8).asString())).isEqualTo(1250);
        for (var name : get(boss, base + "/reports")) {
            for (var format : new String[] {"json", "csv", "pdf"}) {
                var reply = send(HttpRequest.newBuilder().GET(),
                        base + "/reports/" + name.asString() + "?format=" + format, boss.access());
                assertThat(reply.statusCode()).as(name.asString() + " " + format).isEqualTo(200);
            }
        }
        var csv = send(HttpRequest.newBuilder().GET(), base + "/reports/register?format=csv", boss.access());
        assertThat(new String(csv.body(), StandardCharsets.UTF_8)).contains("\"'=Laptop\"");
        var dashboard = get(boss, base + "/dashboard");
        assertThat(dashboard.get("totalAssets").asInt()).isEqualTo(2);
        assertThat(dashboard.get("unassigned").asInt()).isEqualTo(2);

        var outsider = signUp("outsider@example.com");
        assertThat(call("GET", base + "/reports/register", outsider.access(), null).status()).isEqualTo(404);
        assertThat(call("GET", base + "/dashboard", outsider.access(), null).status()).isEqualTo(404);
    }
}
