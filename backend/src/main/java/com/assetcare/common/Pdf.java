package com.assetcare.common;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;

/** Plain text pages: wrapped lines, A4 portrait. */
public final class Pdf {
    private Pdf() {}

    public record Line(String text, boolean bold, int size) {}

    public static byte[] render(List<Line> lines) {
        var regular = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
        var bold = new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD);
        var margin = 50f;
        var width = PDRectangle.A4.getWidth() - 2 * margin;
        var top = PDRectangle.A4.getHeight() - margin;
        try (var document = new PDDocument(); var out = new ByteArrayOutputStream()) {
            PDPageContentStream stream = null;
            var y = 0f;
            try {
                for (var line : lines) {
                    var font = line.bold() ? bold : regular;
                    for (var part : wrap(printable(line.text(), font), font, line.size(), width)) {
                        if (stream == null || y < margin) {
                            if (stream != null) stream.close();
                            var page = new PDPage(PDRectangle.A4);
                            document.addPage(page);
                            stream = new PDPageContentStream(document, page);
                            y = top;
                        }
                        stream.beginText();
                        stream.setFont(font, line.size());
                        stream.newLineAtOffset(margin, y);
                        stream.showText(part);
                        stream.endText();
                        y -= line.size() * 1.5f;
                    }
                }
            } finally {
                if (stream != null) stream.close();
            }
            document.save(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** The built-in PDF fonts cover Latin script only. Anything else becomes "?". */
    private static String printable(String text, PDFont font) throws IOException {
        var out = new StringBuilder();
        for (var codePoint : text.replaceAll("\\s+", " ").codePoints().toArray()) {
            var character = Character.toString(codePoint);
            try {
                font.encode(character);
                out.append(character);
            } catch (IllegalArgumentException e) {
                out.append('?');
            }
        }
        return out.toString();
    }

    private static List<String> wrap(String text, PDFont font, int size, float width) throws IOException {
        var parts = new ArrayList<String>();
        var current = new StringBuilder();
        for (var i = 0; i < text.length(); i++) {
            current.append(text.charAt(i));
            if (font.getStringWidth(current.toString()) / 1000 * size > width) {
                var space = current.lastIndexOf(" ");
                var cut = space > 0 ? space : current.length() - 1;
                parts.add(current.substring(0, cut));
                current = new StringBuilder(current.substring(cut).stripLeading());
            }
        }
        parts.add(current.toString());
        return parts;
    }
}
