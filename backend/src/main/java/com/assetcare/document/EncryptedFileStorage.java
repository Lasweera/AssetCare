package com.assetcare.document;

import com.assetcare.common.AppProperties;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Arrays;
import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;

/**
 * AES-256-GCM over whatever holds the files, keyed from DATA_KEY. Each file is bound to its own storage key, so one
 * stored file cannot be swapped for another. Files written before encryption carry no marker and are read as they are.
 */
@Component
class EncryptedFileStorage implements FileStorage {
    private static final byte[] MARKER = "ACENC1".getBytes(StandardCharsets.US_ASCII);
    private static final int IV_LENGTH = 12;

    private final RawStorage raw;
    private final SecretKey secret;
    private final SecureRandom random = new SecureRandom();

    EncryptedFileStorage(RawStorage raw, AppProperties properties) {
        this.raw = raw;
        try {
            secret = new SecretKeySpec(MessageDigest.getInstance("SHA-256")
                    .digest(("files:" + properties.dataKey()).getBytes(StandardCharsets.UTF_8)), "AES");
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    @Override
    public void save(String key, byte[] content) {
        var iv = new byte[IV_LENGTH];
        random.nextBytes(iv);
        var sealed = run(Cipher.ENCRYPT_MODE, key, iv, content, 0, content.length);
        raw.save(key, ByteBuffer.allocate(MARKER.length + IV_LENGTH + sealed.length)
                .put(MARKER).put(iv).put(sealed).array());
    }

    @Override
    public Resource load(String key) {
        byte[] stored;
        try (var input = raw.load(key).getInputStream()) {
            stored = input.readAllBytes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        if (stored.length < MARKER.length + IV_LENGTH
                || !Arrays.equals(stored, 0, MARKER.length, MARKER, 0, MARKER.length)) {
            return new ByteArrayResource(stored);
        }
        var start = MARKER.length + IV_LENGTH;
        var iv = Arrays.copyOfRange(stored, MARKER.length, start);
        return new ByteArrayResource(run(Cipher.DECRYPT_MODE, key, iv, stored, start, stored.length - start));
    }

    @Override
    public void delete(String key) {
        raw.delete(key);
    }

    private byte[] run(int mode, String key, byte[] iv, byte[] input, int offset, int length) {
        try {
            var cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(mode, secret, new GCMParameterSpec(128, iv));
            cipher.updateAAD(key.getBytes(StandardCharsets.UTF_8));
            return cipher.doFinal(input, offset, length);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Could not read a stored file. Was DATA_KEY changed?", e);
        }
    }
}
