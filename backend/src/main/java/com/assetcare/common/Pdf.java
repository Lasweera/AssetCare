package com.assetcare.common;

import java.awt.Font;
import java.awt.FontFormatException;
import java.awt.font.FontRenderContext;
import java.awt.font.GlyphVector;
import java.awt.geom.AffineTransform;
import java.awt.geom.PathIterator;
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

/**
 * Plain text pages: wrapped lines, A4 portrait.
 *
 * <p>Latin text uses the built-in PDF fonts. Sinhala and Tamil need their letters reordered and joined, which
 * the PDF library cannot do, so Java's text engine lays those out and they are drawn as outlines.
 */
public final class Pdf {
    private Pdf() {}

    public record Line(String text, boolean bold, int size) {}

    private enum Script { LATIN, SINHALA, TAMIL }

    private record Run(String text, Script script) {}

    private static final FontRenderContext CONTEXT = new FontRenderContext(new AffineTransform(), true, true);
    private static final Font SINHALA = font("NotoSansSinhala-Regular");
    private static final Font SINHALA_BOLD = font("NotoSansSinhala-Bold");
    private static final Font TAMIL = font("NotoSansTamil-Regular");
    private static final Font TAMIL_BOLD = font("NotoSansTamil-Bold");

    private static Font font(String name) {
        try (var in = Pdf.class.getResourceAsStream("/fonts/" + name + ".ttf")) {
            return Font.createFont(Font.TRUETYPE_FONT, in);
        } catch (IOException | FontFormatException e) {
            throw new IllegalStateException("Font " + name + " could not be loaded", e);
        }
    }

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
                    var text = line.text().replaceAll("\\s+", " ");
                    for (var part : wrap(text, font, line, width)) {
                        if (stream == null || y < margin) {
                            if (stream != null) stream.close();
                            var page = new PDPage(PDRectangle.A4);
                            document.addPage(page);
                            stream = new PDPageContentStream(document, page);
                            y = top;
                        }
                        var x = margin;
                        for (var run : runs(part)) {
                            if (run.script() == Script.LATIN) {
                                var safe = printable(run.text(), font);
                                stream.beginText();
                                stream.setFont(font, line.size());
                                stream.newLineAtOffset(x, y);
                                stream.showText(safe);
                                stream.endText();
                                x += font.getStringWidth(safe) / 1000 * line.size();
                            } else {
                                var glyphs = shape(run, line);
                                draw(stream, glyphs, x, y);
                                x += (float) glyphs.getGlyphPosition(glyphs.getNumGlyphs()).getX();
                            }
                        }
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

    private static Script script(int codePoint) {
        if (codePoint >= 0x0D80 && codePoint <= 0x0DFF) return Script.SINHALA;
        if (codePoint >= 0x0B80 && codePoint <= 0x0BFF) return Script.TAMIL;
        return Script.LATIN;
    }

    private static List<Run> runs(String text) {
        var runs = new ArrayList<Run>();
        var current = new StringBuilder();
        var script = Script.LATIN;
        for (var codePoint : text.codePoints().toArray()) {
            // Joiners belong to whatever they are joining.
            var next = codePoint == 0x200C || codePoint == 0x200D ? script : script(codePoint);
            if (next != script && !current.isEmpty()) {
                runs.add(new Run(current.toString(), script));
                current.setLength(0);
            }
            script = next;
            current.appendCodePoint(codePoint);
        }
        if (!current.isEmpty()) runs.add(new Run(current.toString(), script));
        return runs;
    }

    private static GlyphVector shape(Run run, Line line) {
        var font = run.script() == Script.SINHALA
                ? (line.bold() ? SINHALA_BOLD : SINHALA)
                : (line.bold() ? TAMIL_BOLD : TAMIL);
        var characters = run.text().toCharArray();
        return font.deriveFont((float) line.size())
                .layoutGlyphVector(CONTEXT, characters, 0, characters.length, Font.LAYOUT_LEFT_TO_RIGHT);
    }

    /** Fills the outline. Java measures downwards from the baseline and PDF upwards. */
    private static void draw(PDPageContentStream stream, GlyphVector glyphs, float x, float y) throws IOException {
        var path = glyphs.getOutline().getPathIterator(null);
        var c = new float[6];
        var lastX = 0f;
        var lastY = 0f;
        var drawn = false;
        while (!path.isDone()) {
            switch (path.currentSegment(c)) {
                case PathIterator.SEG_MOVETO -> {
                    stream.moveTo(x + c[0], y - c[1]);
                    lastX = c[0];
                    lastY = c[1];
                }
                case PathIterator.SEG_LINETO -> {
                    stream.lineTo(x + c[0], y - c[1]);
                    lastX = c[0];
                    lastY = c[1];
                    drawn = true;
                }
                case PathIterator.SEG_QUADTO -> {
                    // PDF only has cubic curves.
                    stream.curveTo(x + lastX + (c[0] - lastX) * 2 / 3, y - (lastY + (c[1] - lastY) * 2 / 3),
                            x + c[2] + (c[0] - c[2]) * 2 / 3, y - (c[3] + (c[1] - c[3]) * 2 / 3),
                            x + c[2], y - c[3]);
                    lastX = c[2];
                    lastY = c[3];
                    drawn = true;
                }
                case PathIterator.SEG_CUBICTO -> {
                    stream.curveTo(x + c[0], y - c[1], x + c[2], y - c[3], x + c[4], y - c[5]);
                    lastX = c[4];
                    lastY = c[5];
                    drawn = true;
                }
                default -> stream.closePath();
            }
            path.next();
        }
        if (drawn) stream.fill();
    }

    /** The built-in PDF fonts cover Latin script only. Anything else they are given becomes "?". */
    private static String printable(String text, PDFont font) throws IOException {
        var out = new StringBuilder();
        for (var codePoint : text.codePoints().toArray()) {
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

    private static float width(String text, PDFont font, Line line) throws IOException {
        var total = 0f;
        for (var run : runs(text)) {
            if (run.script() == Script.LATIN) {
                total += font.getStringWidth(printable(run.text(), font)) / 1000 * line.size();
            } else {
                var glyphs = shape(run, line);
                total += (float) glyphs.getGlyphPosition(glyphs.getNumGlyphs()).getX();
            }
        }
        return total;
    }

    /** Breaks between words; a single word wider than the page is cut between characters. */
    private static List<String> wrap(String text, PDFont font, Line line, float width) throws IOException {
        var parts = new ArrayList<String>();
        var current = "";
        for (var word : text.split(" ")) {
            var candidate = current.isEmpty() ? word : current + " " + word;
            if (width(candidate, font, line) <= width) {
                current = candidate;
                continue;
            }
            if (!current.isEmpty()) parts.add(current);
            current = word;
            while (width(current, font, line) > width) {
                var cut = current.length() - 1;
                while (cut > 1 && width(current.substring(0, cut), font, line) > width) cut--;
                parts.add(current.substring(0, cut));
                current = current.substring(cut);
            }
        }
        parts.add(current);
        return parts;
    }
}
