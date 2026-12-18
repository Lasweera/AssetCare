package com.assetcare.qr;

import com.assetcare.asset.Asset;
import com.assetcare.asset.AssetAccess;
import com.assetcare.common.AppProperties;
import com.assetcare.common.Tokens;
import com.assetcare.security.AuthUser;
import com.assetcare.workspace.Permission;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** A4 sheets of QR labels. An asset without a private code gets one. */
@RestController
@RequestMapping("/api/v1/workspaces/{workspaceId}/labels")
class LabelController {
    enum LabelSize {
        SMALL(4), MEDIUM(3), LARGE(2);

        final int columns;

        LabelSize(int columns) {
            this.columns = columns;
        }
    }

    record LabelRequest(@NotEmpty @Size(max = 200) List<@NotNull UUID> assetIds, LabelSize size) {}

    private final QrCodeRepository codes;
    private final AssetAccess assets;
    private final AppProperties properties;

    LabelController(QrCodeRepository codes, AssetAccess assets, AppProperties properties) {
        this.codes = codes;
        this.assets = assets;
        this.properties = properties;
    }

    @PostMapping @Transactional
    public ResponseEntity<byte[]> sheet(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId,
            @Valid @RequestBody LabelRequest body) {
        var columns = (body.size() == null ? LabelSize.MEDIUM : body.size()).columns;
        var cell = (PDRectangle.A4.getWidth() - 40) / columns;
        var height = cell + 24;
        var rows = (int) ((PDRectangle.A4.getHeight() - 40) / height);
        try (var document = new PDDocument(); var out = new ByteArrayOutputStream()) {
            var font = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
            PDPageContentStream stream = null;
            var index = 0;
            try {
                for (var assetId : body.assetIds()) {
                    var asset = assets.requireActive(user.id(), workspaceId, assetId, Permission.WRITE_ASSETS);
                    var slot = index++ % (columns * rows);
                    if (slot == 0) {
                        if (stream != null) stream.close();
                        var page = new PDPage(PDRectangle.A4);
                        document.addPage(page);
                        stream = new PDPageContentStream(document, page);
                    }
                    var x = 20 + (slot % columns) * cell;
                    var y = PDRectangle.A4.getHeight() - 20 - (slot / columns + 1) * height;
                    var image = PDImageXObject.createFromByteArray(document, QrImage.png(url(asset), 400), "qr");
                    stream.drawImage(image, x + 8, y + 24, cell - 16, cell - 16);
                    text(stream, font, x + 8, y + 16, asset.getName(), cell - 16);
                    text(stream, font, x + 8, y + 6, asset.getPublicCode(), cell - 16);
                }
            } finally {
                if (stream != null) stream.close();
            }
            document.save(out);
            return ResponseEntity.ok()
                    .contentType(MediaType.APPLICATION_PDF)
                    .header(HttpHeaders.CONTENT_DISPOSITION,
                            ContentDisposition.attachment().filename("labels.pdf").build().toString())
                    .body(out.toByteArray());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private String url(Asset asset) {
        var code = codes.findByAssetIdOrderByCreatedAt(asset.getId()).stream()
                .filter(c -> c.isUsable() && !c.isPublicView()).findFirst()
                .orElseGet(() -> {
                    var created = new QrCode(asset.getId(), Tokens.random());
                    created.share(false, List.of(), null);
                    return codes.saveAndFlush(created);
                });
        return properties.webOrigin() + "/p/" + code.getToken();
    }

    /** Cut to fit, and limited to what the built-in font can draw. */
    private static void text(PDPageContentStream stream, PDType1Font font, float x, float y, String text, float width)
            throws IOException {
        var safe = text.codePoints().mapToObj(c -> c >= 32 && c < 127 ? Character.toString(c) : "?")
                .collect(Collectors.joining());
        while (!safe.isEmpty() && font.getStringWidth(safe) / 1000 * 8 > width) {
            safe = safe.substring(0, safe.length() - 1);
        }
        stream.beginText();
        stream.setFont(font, 8);
        stream.newLineAtOffset(x, y);
        stream.showText(safe);
        stream.endText();
    }
}
