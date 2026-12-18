package com.assetcare.user;

import com.assetcare.common.Text;
import com.assetcare.security.AuthUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.Optional;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** A service provider asks to be checked. Only a person running the service can say yes. */
@RestController
@RequestMapping("/api/v1/users/me/provider-verification")
class ProviderVerificationController {
    record Request(@NotBlank @Size(max = 160) String providerName, @Size(max = 160) String organisation,
            /** How we can check: a registration number, licence, website or other reference. */
            @NotBlank @Size(max = 2000) String evidence) {
        Request {
            providerName = Text.clean(providerName);
            organisation = Text.clean(organisation);
            evidence = Text.clean(evidence);
        }
    }

    record State(String providerName, String organisation, String evidence, String status, String note) {}

    private final JdbcClient db;

    ProviderVerificationController(JdbcClient db) {
        this.db = db;
    }

    @GetMapping
    Optional<State> mine(@AuthenticationPrincipal AuthUser user) {
        return db.sql("""
                select provider_name, organisation, evidence, status, note from provider_verification
                where user_id = ?""")
                .param(user.id()).query(State.class).optional();
    }

    /** Asking again, with changed details, puts the request back to waiting. */
    @PutMapping @ResponseStatus(HttpStatus.NO_CONTENT)
    void ask(@AuthenticationPrincipal AuthUser user, @Valid @RequestBody Request body) {
        db.sql("""
                insert into provider_verification (user_id, provider_name, organisation, evidence)
                values (?, ?, ?, ?) on conflict (user_id) do update set provider_name = excluded.provider_name,
                    organisation = excluded.organisation, evidence = excluded.evidence, status = 'PENDING',
                    note = null, requested_at = now(), decided_by_id = null, decided_at = null""")
                .params(user.id(), body.providerName(), body.organisation(), body.evidence()).update();
    }
}
