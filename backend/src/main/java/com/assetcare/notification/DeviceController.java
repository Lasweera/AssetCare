package com.assetcare.notification;

import com.assetcare.security.AuthUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Where to push a person's notifications. */
@RestController
@RequestMapping("/api/v1/devices")
class DeviceController {
    record Device(@NotBlank @Size(max = 512) String token) {}

    private final JdbcClient db;

    DeviceController(JdbcClient db) {
        this.db = db;
    }

    /** A phone has one owner: whoever signed in on it last. */
    @PutMapping @ResponseStatus(HttpStatus.NO_CONTENT)
    void register(@AuthenticationPrincipal AuthUser user, @Valid @RequestBody Device body) {
        db.sql("""
                insert into device_token (token, user_id, session_id) values (?, ?, ?)
                on conflict (token) do update set user_id = excluded.user_id, session_id = excluded.session_id""")
                .params(body.token(), user.id(), user.sessionId()).update();
    }

    @PostMapping("/remove") @ResponseStatus(HttpStatus.NO_CONTENT)
    void remove(@AuthenticationPrincipal AuthUser user, @Valid @RequestBody Device body) {
        db.sql("delete from device_token where token = ? and user_id = ?").params(body.token(), user.id()).update();
    }
}
