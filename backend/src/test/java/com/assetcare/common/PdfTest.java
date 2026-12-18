package com.assetcare.common;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import javax.imageio.ImageIO;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;

class PdfTest {
    @Test
    void latinStaysTextAndSinhalaAndTamilAreDrawn() throws Exception {
        var bytes = Pdf.render(List.of(
                new Pdf.Line("Asset history", true, 16),
                new Pdf.Line("Name: ශීතකරණය (kitchen)", false, 12),
                new Pdf.Line("Name: குளிர்சாதனப் பெட்டி", false, 12),
                new Pdf.Line("කොළඹ ".repeat(60), false, 12),
                new Pdf.Line("x".repeat(300), false, 12)));
        try (var document = Loader.loadPDF(bytes)) {
            var text = new PDFTextStripper().getText(document);
            assertThat(text).contains("Asset history", "Name:", "(kitchen)").doesNotContain("?");
            var picture = new PDFRenderer(document).renderImageWithDPI(0, 110);
            Files.createDirectories(Path.of("target"));
            ImageIO.write(picture, "png", Path.of("target/pdf-sample.png").toFile());
        }
    }
}
