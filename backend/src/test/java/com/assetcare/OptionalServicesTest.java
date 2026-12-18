package com.assetcare;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.Color;
import java.awt.Font;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.test.context.TestPropertySource;

/**
 * The scanner, the object store and text recognition, against the real programs. Needs
 * {@code docker compose --profile full up -d} and an image with Tesseract; run with OPTIONAL_SERVICES=true.
 */
@EnabledIfEnvironmentVariable(named = "OPTIONAL_SERVICES", matches = "true")
@TestPropertySource(properties = {
        "app.clamav.host=127.0.0.1",
        "app.s3.endpoint=http://127.0.0.1:8333",
        "app.s3.bucket=assetcare-test",
        "app.s3.access-key=assetcare",
        "app.s3.secret-key=assetcare_dev_secret",
        "app.ocr.command=${OCR_TEST_COMMAND:docker run --rm -i assetcare-tesseract:test}"})
class OptionalServicesTest extends ApiTestSupport {
    @Test
    void aCleanPictureIsStoredAndReadAndMalwareIsRefused() throws Exception {
        var owner = signUp("optional@example.test").access();
        var workspace = call("GET", "/workspaces", owner, null).body().get(0).get("id").asString();
        var base = "/workspaces/" + workspace + "/assets";
        var asset = call("POST", base, owner, Map.of("name", "Fridge")).body().get("asset").get("id").asString();
        var documents = base + "/" + asset + "/documents";

        var picture = receipt();
        var uploaded = upload(documents, owner, "receipt.png", picture, Map.of("type", "RECEIPT"));
        assertThat(uploaded.status()).isEqualTo(201);
        var id = uploaded.body().get("id").asString();

        var read = call("GET", documents + "/" + id + "/suggestions", owner, null).body();
        assertThat(read.get("readable").asBoolean()).isTrue();
        assertThat(read.get("suggestedType").asString()).isEqualTo("RECEIPT");
        assertThat(read.get("suggestions").toString()).contains("2025-03-05", "SN15007");

        // The industry's harmless test string, split so that no scanner flags this source file.
        var eicar = "X5O!P%@AP[4\\PZX54(P^)7CC)7}$" + "EICAR-STANDARD-ANTIVIRUS-TEST-FILE!$H+H*";
        var infected = upload(documents, owner, "bad.pdf", ("%PDF-1.4\n" + eicar).getBytes(StandardCharsets.US_ASCII),
                Map.of("type", "MANUAL"));
        var bare = upload(documents, owner, "bad2.pdf", pdfAttaching(eicar), Map.of("type", "MANUAL"));
        assertThat(infected.status() == 400 || bare.status() == 400).isTrue();
    }

    private static byte[] receipt() throws Exception {
        var image = new BufferedImage(900, 400, BufferedImage.TYPE_INT_RGB);
        var g = image.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, 900, 400);
        g.setColor(Color.BLACK);
        g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 40));
        g.drawString("RECEIPT", 40, 70);
        g.drawString("Date: 2025-03-05", 40, 160);
        g.drawString("Serial No: SN15007", 40, 250);
        g.dispose();
        var out = new ByteArrayOutputStream();
        ImageIO.write(image, "png", out);
        return out.toByteArray();
    }

    private static byte[] pdfAttaching(String content) throws Exception {
        try (var document = new org.apache.pdfbox.pdmodel.PDDocument(); var out = new ByteArrayOutputStream()) {
            document.addPage(new org.apache.pdfbox.pdmodel.PDPage());
            var file = new org.apache.pdfbox.pdmodel.common.filespecification.PDComplexFileSpecification();
            file.setFile("test.com");
            file.setEmbeddedFile(new org.apache.pdfbox.pdmodel.common.filespecification.PDEmbeddedFile(document,
                    new java.io.ByteArrayInputStream(content.getBytes(StandardCharsets.US_ASCII))));
            var tree = new org.apache.pdfbox.pdmodel.PDEmbeddedFilesNameTreeNode();
            tree.setNames(Map.of("test", file));
            var names = new org.apache.pdfbox.pdmodel.PDDocumentNameDictionary(document.getDocumentCatalog());
            names.setEmbeddedFiles(tree);
            document.getDocumentCatalog().setNames(names);
            document.save(out);
            return out.toByteArray();
        }
    }
}
