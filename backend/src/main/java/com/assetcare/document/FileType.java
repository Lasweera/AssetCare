package com.assetcare.document;

import java.util.Arrays;
import java.util.Optional;

/** Decided from the file's first bytes. The name and the declared content type are not trusted. */
enum FileType {
    PDF("application/pdf"), PNG("image/png"), JPEG("image/jpeg"), WEBP("image/webp");

    final String mimeType;

    FileType(String mimeType) {
        this.mimeType = mimeType;
    }

    static Optional<FileType> detect(byte[] b) {
        if (startsWith(b, 0, '%', 'P', 'D', 'F', '-')) return Optional.of(PDF);
        if (startsWith(b, 0, 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n')) return Optional.of(PNG);
        if (startsWith(b, 0, 0xFF, 0xD8, 0xFF)) return Optional.of(JPEG);
        if (startsWith(b, 0, 'R', 'I', 'F', 'F') && startsWith(b, 8, 'W', 'E', 'B', 'P')) return Optional.of(WEBP);
        return Optional.empty();
    }

    private static boolean startsWith(byte[] content, int offset, int... signature) {
        if (content.length < offset + signature.length) return false;
        var expected = new byte[signature.length];
        for (var i = 0; i < signature.length; i++) expected[i] = (byte) signature[i];
        return Arrays.equals(content, offset, offset + signature.length, expected, 0, signature.length);
    }
}
