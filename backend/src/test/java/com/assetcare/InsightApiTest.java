package com.assetcare;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.http.HttpRequest;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipInputStream;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

class InsightApiTest extends ApiTestSupport {
    private Tokens owner;
    private String base;
    private String asset;

    @BeforeEach
    void setUp() {
        owner = signUp("owner@example.com");
        base = "/workspaces/" + call("GET", "/workspaces", owner.access(), null).body().get(0).get("id").asString();
        asset = register("Fridge", "XR-500", "SN1500");
    }

    private String register(String name, String model, String serial) {
        return post("/assets", Map.of("name", name, "brand", "Acme", "model", model, "serialNumber", serial))
                .get("asset").get("id").asString();
    }

    private JsonNode get(String path) {
        var reply = call("GET", base + path, owner.access(), null);
        assertThat(reply.status()).as(path + " " + reply.raw()).isEqualTo(200);
        return reply.body();
    }

    private JsonNode post(String path, Object body) {
        var reply = call("POST", base + path, owner.access(), body);
        assertThat(reply.status()).as(path + " " + reply.raw()).isIn(200, 201);
        return reply.body();
    }

    private String item(String rest) {
        return "/assets/" + asset + rest;
    }

    private static byte[] pdf(String... lines) throws IOException {
        try (var document = new PDDocument(); var out = new ByteArrayOutputStream()) {
            var page = new PDPage();
            document.addPage(page);
            try (var stream = new PDPageContentStream(document, page)) {
                var y = 700;
                for (var line : lines) {
                    stream.beginText();
                    stream.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 11);
                    stream.newLineAtOffset(50, y -= 20);
                    stream.showText(line);
                    stream.endText();
                }
            }
            document.save(out);
            return out.toByteArray();
        }
    }

    @Test
    void totalsOwnershipCostAndComparesRepairWithReplacement() {
        post(item("/purchases"), Map.of("price", 100000, "currency", "LKR", "purchasedOn", "2023-01-10"));
        post(item("/costs"), Map.of("kind", "INSURANCE", "amount", 5000, "currency", "LKR",
                "incurredOn", "2024-01-01"));
        post(item("/costs"), Map.of("kind", "RECOVERY", "amount", 2000, "currency", "LKR",
                "incurredOn", "2024-02-01"));
        post(item("/repairs"), Map.of("issue", "Compressor", "partsCost", 30000, "currency", "LKR"));

        var total = get("/analytics/costs?by=asset").get(0);
        assertThat(total.get("total").asDouble()).isEqualTo(103000);
        assertThat(total.get("estimatedRepairs").asDouble()).isEqualTo(30000);
        for (var by : new String[] {"category", "location", "department", "month"}) {
            assertThat(get("/analytics/costs?by=" + by)).isNotEmpty();
        }

        var advice = post(item("/repair-or-replace"), Map.of("currency", "LKR", "repairCost", 30000,
                "replacementCost", 120000, "yearsIfRepaired", 2, "replacementYears", 10,
                "resaleIfReplaced", 20000));
        assertThat(advice.get("repairToReplacement").asDouble()).isEqualTo(0.25);
        assertThat(advice.get("scenarios").get(0).get("costPerYear").asDouble()).isEqualTo(15000);
        assertThat(advice.get("scenarios").get(1).get("costPerYear").asDouble()).isEqualTo(10000);
        assertThat(advice.get("lowerCostPerYear").asString()).isEqualTo("REPLACE");
        assertThat(advice.get("spentSoFar").asDouble()).isEqualTo(103000);
    }

    @Test
    void reportsConditionTrendAndInsights() {
        post(item("/inspections"), Map.of("condition", "GOOD", "inspectedAt", "2024-01-01T00:00:00Z"));
        post(item("/inspections"), Map.of("condition", "POOR", "defects", "Rust"));
        post(item("/repairs"), Map.of("issue", "Leak"));
        post(item("/repairs"), Map.of("issue", "Noise"));
        var condition = get(item("/condition"));
        assertThat(condition.get("trend").asString()).isEqualTo("DECLINING");
        assertThat(condition.get("repairsInLastYear").asInt()).isEqualTo(2);
        var insights = get("/insights");
        assertThat(insights.get(1).get("assets")).hasSize(1);
        assertThat(insights.get(3).get("assets")).hasSize(1);
    }

    @Test
    void matchesRecallsOnModelAndSerialNotBrandAlone() {
        register("Outside range", "XR-500", "SN9000");
        register("Other model", "ZZ-1", "SN1500");
        register("Odd serial", "xr-500", "ABC");
        var notice = post("/recalls", Map.of("title", "Fire risk", "authority", "Consumer Authority",
                "announcedOn", "2025-01-01", "brand", "acme", "model", "XR-500", "serialFrom", "SN1000",
                "serialTo", "SN2000", "risk", "Fire", "recommendedAction", "Unplug",
                "sourceUrl", "https://example.org/recall"));
        var matches = get("/recalls/matches");
        assertThat(matches.valueStream().map(m -> m.get("assetName").asString() + " " + m.get("confidence")
                .asString())).containsExactlyInAnyOrder("Fridge EXACT", "Odd serial POSSIBLE");
        var path = base + "/recalls/" + notice.get("id").asString() + "/assets/" + asset;
        assertThat(call("PUT", path, owner.access(), Map.of("status", "RESOLVED")).status()).isEqualTo(204);
        assertThat(get("/recalls/matches").valueStream().map(m -> m.get("reviewStatus").asString("")))
                .contains("RESOLVED");
    }

    @Test
    void suggestsDetailsFromAPdfAndBuildsARecoveryPack() throws IOException {
        var invoice = pdf("TAX INVOICE", "Invoice No: INV-204", "Date: 05/03/2025", "Serial No: SN1500",
                "2 year warranty", "Sub total LKR 90,000.00", "Total LKR 99,500.00");
        var uploaded = upload(base + item("/documents"), owner.access(), "invoice.pdf", invoice,
                Map.of("type", "INVOICE"));
        assertThat(uploaded.status()).isEqualTo(201);
        var result = get(item("/documents/" + uploaded.body().get("id").asString() + "/suggestions"));
        assertThat(result.get("suggestedType").asString()).isEqualTo("INVOICE");
        var values = result.get("suggestions").valueStream()
                .map(s -> s.get("field").asString() + "=" + s.get("value").asString()).toList();
        assertThat(values).contains("invoiceNumber=INV-204", "date=2025-03-05", "serialNumber=SN1500",
                "warrantyMonths=24", "total=LKR 99500.00");

        var reply = send(HttpRequest.newBuilder()
                        .header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString("{\"assetIds\":[\"" + asset + "\"]}")),
                base + "/recovery-pack", owner.access());
        assertThat(reply.statusCode()).isEqualTo(200);
        var names = new ArrayList<String>();
        try (var zip = new ZipInputStream(new ByteArrayInputStream(reply.body()))) {
            for (var entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
                names.add(entry.getName());
            }
        }
        assertThat(names).hasSize(3).contains("inventory.pdf", "inventory.csv")
                .anyMatch(n -> n.endsWith("1-invoice.pdf"));

        var outsider = signUp("outsider@example.com");
        assertThat(call("GET", base + "/insights", outsider.access(), null).status()).isEqualTo(404);
        assertThat(call("POST", base + "/recovery-pack", outsider.access(), Map.of("assetIds", List.of(asset)))
                .status()).isEqualTo(404);
    }
}
