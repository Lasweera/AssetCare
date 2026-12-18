package com.assetcare.insight;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import javax.imageio.ImageIO;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Reads photos and scanned pages with Tesseract, run as a separate program on this server. Off unless
 * app.ocr.command is set.
 */
@Component
class TextRecognition {
    private static final int PAGES = 3;

    private final List<String> command;

    TextRecognition(@Value("${app.ocr.command:}") String command, @Value("${app.ocr.languages:eng}") String languages) {
        var parts = new ArrayList<String>();
        if (!command.isBlank()) {
            parts.addAll(List.of(command.strip().split("\\s+")));
            parts.addAll(List.of("stdin", "stdout", "-l", languages));
        }
        this.command = parts;
    }

    boolean available() {
        return !command.isEmpty();
    }

    /** Text in a picture, or an empty string if it could not be read. */
    String image(byte[] picture) {
        if (!available()) return "";
        try {
            var output = Files.createTempFile("ocr", ".txt");
            try {
                var process = new ProcessBuilder(command)
                        .redirectOutput(output.toFile())
                        .redirectError(ProcessBuilder.Redirect.DISCARD)
                        .start();
                try (var in = process.getOutputStream()) {
                    in.write(picture);
                }
                if (!process.waitFor(30, TimeUnit.SECONDS)) {
                    process.destroyForcibly();
                    return "";
                }
                return process.exitValue() == 0 ? Files.readString(output, StandardCharsets.UTF_8) : "";
            } finally {
                Files.deleteIfExists(output);
            }
        } catch (IOException e) {
            LoggerFactory.getLogger(TextRecognition.class).warn("Text recognition failed: {}", e.toString());
            return "";
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return "";
        }
    }

    /** A PDF that is only pictures of pages. */
    String scannedPdf(byte[] pdf) {
        if (!available()) return "";
        var text = new StringBuilder();
        try (var document = Loader.loadPDF(pdf)) {
            var renderer = new PDFRenderer(document);
            for (var i = 0; i < Math.min(PAGES, document.getNumberOfPages()); i++) {
                var box = document.getPage(i).getCropBox();
                // A page claiming to be huge must not exhaust memory.
                if (box.getWidth() * box.getHeight() > 2_000_000) continue;
                BufferedImage page = renderer.renderImageWithDPI(i, 200, ImageType.GRAY);
                var png = new ByteArrayOutputStream();
                ImageIO.write(page, "png", png);
                text.append(image(png.toByteArray())).append('\n');
            }
        } catch (IOException | RuntimeException e) {
            return "";
        }
        return text.toString();
    }
}
