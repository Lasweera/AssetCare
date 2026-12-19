package com.assetcare.support;

import com.assetcare.common.Errors;
import com.assetcare.common.RateLimited;
import com.assetcare.common.Text;
import com.assetcare.security.AuthUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Asking for help, and reporting abuse. Administration reads and answers these. */
@RestController
class SupportController {
    record Request(@jakarta.validation.constraints.Pattern(regexp = "SUPPORT|ABUSE") String kind,
            @NotBlank @Size(max = 120) String subject, @NotBlank @Size(max = 2000) String message) {
        Request {
            kind = kind == null ? "SUPPORT" : kind;
            subject = Text.clean(subject);
        }
    }

    record Report(@NotBlank @Size(max = 2000) String message) {}

    private final JdbcClient db;

    SupportController(JdbcClient db) {
        this.db = db;
    }

    @PostMapping("/api/v1/support") @ResponseStatus(HttpStatus.CREATED) @RateLimited
    void ask(@AuthenticationPrincipal AuthUser user, @Valid @RequestBody Request body) {
        add(body.kind(), user.id(), null, body.subject(), body.message());
    }

    @GetMapping("/api/v1/support")
    List<Map<String, Object>> mine(@AuthenticationPrincipal AuthUser user) {
        return db.sql("""
                select id, kind, subject, message, status, reply, created_at::text as "createdAt"
                from support_request where user_id = ? order by created_at desc limit 50""")
                .param(user.id()).query().listOfRows();
    }

    /** From a scanned label, by someone who may have no account. */
    @PostMapping("/api/v1/public/passports/{token}/report") @ResponseStatus(HttpStatus.CREATED) @RateLimited
    void report(@PathVariable String token, @Valid @RequestBody Report body) {
        var asset = db.sql("""
                select asset_id from qr_code where token = ? and is_public and revoked_at is null
                    and (expires_at is null or expires_at > now())""")
                .param(token).query(UUID.class).optional()
                .orElseThrow(() -> Errors.notFound("Not found"));
        add("ABUSE", null, asset, "Report about a public page", body.message());
    }

    private void add(String kind, UUID userId, UUID assetId, String subject, String message) {
        db.sql("insert into support_request (kind, user_id, asset_id, subject, message) values (?, ?, ?, ?, ?)")
                .params(kind, userId, assetId, subject, message.strip()).update();
    }
}
