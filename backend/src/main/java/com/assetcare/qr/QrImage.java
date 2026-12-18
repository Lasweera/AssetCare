package com.assetcare.qr;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.WriterException;
import com.google.zxing.client.j2se.MatrixToImageWriter;
import com.google.zxing.qrcode.QRCodeWriter;
import java.io.ByteArrayOutputStream;
import java.io.IOException;

public final class QrImage {
    private QrImage() {}

    public static byte[] png(String content, int size) {
        try (var out = new ByteArrayOutputStream()) {
            var matrix = new QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, size, size);
            MatrixToImageWriter.writeToStream(matrix, "PNG", out);
            return out.toByteArray();
        } catch (WriterException | IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
