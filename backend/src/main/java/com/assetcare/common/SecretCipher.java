package com.assetcare.common;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.stereotype.Component;

/** AES-256-GCM for secrets that must be read back, so a database dump alone does not expose them. */
@Component
public class SecretCipher {
    private static final int IV_LENGTH = 12;

    private final SecretKey key;
    private final SecureRandom random = new SecureRandom();

    SecretCipher(AppProperties properties) {
        try {
            key = new SecretKeySpec(MessageDigest.getInstance("SHA-256")
                    .digest(properties.dataKey().getBytes(StandardCharsets.UTF_8)), "AES");
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    public String encrypt(String text) {
        var iv = new byte[IV_LENGTH];
        random.nextBytes(iv);
        var sealed = run(Cipher.ENCRYPT_MODE, iv, text.getBytes(StandardCharsets.UTF_8));
        return Base64.getEncoder().encodeToString(ByteBuffer.allocate(iv.length + sealed.length).put(iv).put(sealed).array());
    }

    public String decrypt(String stored) {
        var bytes = Base64.getDecoder().decode(stored);
        var iv = java.util.Arrays.copyOf(bytes, IV_LENGTH);
        var sealed = java.util.Arrays.copyOfRange(bytes, IV_LENGTH, bytes.length);
        return new String(run(Cipher.DECRYPT_MODE, iv, sealed), StandardCharsets.UTF_8);
    }

    private byte[] run(int mode, byte[] iv, byte[] input) {
        try {
            var cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(mode, key, new GCMParameterSpec(128, iv));
            return cipher.doFinal(input);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Could not process a stored secret. Was DATA_KEY changed?", e);
        }
    }
}
