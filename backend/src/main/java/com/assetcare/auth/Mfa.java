package com.assetcare.auth;

import com.assetcare.common.SecretCipher;
import com.assetcare.common.Tokens;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** A second step at sign-in: a code from an authenticator app, or a one-use recovery code. */
@Component
public class Mfa {
    private final JdbcClient db;
    private final SecretCipher cipher;

    Mfa(JdbcClient db, SecretCipher cipher) {
        this.db = db;
        this.cipher = cipher;
    }

    public boolean enabled(UUID userId) {
        return db.sql("select mfa_enabled from users where id = ?").param(userId).query(Boolean.class).single();
    }

    /** True once for each valid code. */
    boolean accept(UUID userId, String code) {
        var text = code.replaceAll("[\\s-]", "").toUpperCase(Locale.ROOT);
        if (!text.matches("\\d{6}")) {
            return db.sql("delete from mfa_recovery_code where user_id = ? and code_hash = ?")
                    .params(userId, Tokens.hash(text)).update() == 1;
        }
        var stored = db.sql("select mfa_secret from users where id = ? and mfa_secret is not null")
                .param(userId).query(String.class).optional().orElse(null);
        if (stored == null) return false;
        var step = Totp.matchingStep(cipher.decrypt(stored), text, Instant.now().getEpochSecond());
        return step != null && db.sql("""
                update users set mfa_last_step = :step
                where id = :id and (mfa_last_step is null or mfa_last_step < :step)""")
                .param("step", step).param("id", userId).update() == 1;
    }

    /** Stored but not asked for until a first code proves the app has it. */
    String prepare(UUID userId) {
        var secret = Totp.newSecret();
        db.sql("update users set mfa_secret = ?, mfa_last_step = null where id = ? and not mfa_enabled")
                .params(cipher.encrypt(secret), userId).update();
        return secret;
    }

    /** Returns the recovery codes. They are shown once; only their hashes are kept. */
    @Transactional
    public List<String> enable(UUID userId) {
        db.sql("update users set mfa_enabled = true, updated_at = now() where id = ?").param(userId).update();
        db.sql("delete from mfa_recovery_code where user_id = ?").param(userId).update();
        var random = new SecureRandom();
        var codes = new ArrayList<String>();
        for (var i = 0; i < 8; i++) {
            var code = "%010X".formatted(random.nextLong() & 0xFFFFFFFFFFL);
            db.sql("insert into mfa_recovery_code (user_id, code_hash) values (?, ?)")
                    .params(userId, Tokens.hash(code)).update();
            codes.add(code.substring(0, 5) + "-" + code.substring(5));
        }
        return codes;
    }

    @Transactional
    public void disable(UUID userId) {
        db.sql("""
                update users set mfa_enabled = false, mfa_secret = null, mfa_last_step = null, updated_at = now()
                where id = ?""").param(userId).update();
        db.sql("delete from mfa_recovery_code where user_id = ?").param(userId).update();
    }
}
