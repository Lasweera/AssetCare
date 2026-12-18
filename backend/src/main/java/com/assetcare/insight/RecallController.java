package com.assetcare.insight;

import com.assetcare.asset.AssetAccess;
import com.assetcare.common.Errors;
import com.assetcare.common.Text;
import com.assetcare.security.AuthUser;
import com.assetcare.workspace.AccessService;
import com.assetcare.workspace.Permission;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Recall notices a workspace has copied from an official source, matched against its own assets.
 * No external recall feed is connected.
 */
@RestController
@RequestMapping("/api/v1/workspaces/{workspaceId}/recalls")
class RecallController {
    record NoticeRequest(
            @NotBlank @Size(max = 200) String title,
            @NotBlank @Size(max = 160) String authority,
            @NotNull @PastOrPresent LocalDate announcedOn,
            @NotBlank @Size(max = 120) String brand,
            @NotBlank @Size(max = 120) String model,
            @Size(max = 120) String serialFrom,
            @Size(max = 120) String serialTo,
            @NotBlank @Size(max = 2000) String risk,
            @NotBlank @Size(max = 2000) String recommendedAction,
            @NotBlank @Size(max = 500) @Pattern(regexp = "https://\\S+") String sourceUrl) {
        NoticeRequest {
            title = Text.clean(title);
            authority = Text.clean(authority);
            brand = Text.clean(brand);
            model = Text.clean(model);
            serialFrom = Text.clean(serialFrom);
            serialTo = Text.clean(serialTo);
            risk = Text.clean(risk);
            recommendedAction = Text.clean(recommendedAction);
        }
    }

    record Notice(UUID id, String title, String authority, LocalDate announcedOn, String brand, String model,
            String serialFrom, String serialTo, String risk, String recommendedAction, String sourceUrl,
            LocalDate checkedOn) {}

    record Match(UUID recallId, String title, String authority, String risk, String recommendedAction,
            String sourceUrl, LocalDate checkedOn, UUID assetId, String assetName, String serialNumber,
            String confidence, String reason, String reviewStatus, String reviewNote) {}

    enum ReviewStatus { REVIEWED, RESOLVED, NOT_AFFECTED }

    record Review(@NotNull ReviewStatus status, @Size(max = 500) String note) {}

    private record Candidate(UUID recallId, String title, String authority, String risk, String recommendedAction,
            String sourceUrl, LocalDate checkedOn, String serialFrom, String serialTo, UUID assetId,
            String assetName, String serialNumber, String reviewStatus, String reviewNote) {}

    private static final String NOTICE = """
            id, title, authority, announced_on, brand, model, serial_from, serial_to, risk, recommended_action,
            source_url, checked_on""";

    private final JdbcClient db;
    private final AccessService access;
    private final AssetAccess assets;

    RecallController(JdbcClient db, AccessService access, AssetAccess assets) {
        this.db = db;
        this.access = access;
        this.assets = assets;
    }

    @GetMapping
    List<Notice> list(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId) {
        access.require(user.id(), workspaceId, Permission.READ_ASSETS);
        return db.sql("select " + NOTICE + " from recall_notice where workspace_id = ? order by announced_on desc")
                .param(workspaceId).query(Notice.class).list();
    }

    @PostMapping @ResponseStatus(HttpStatus.CREATED)
    Notice add(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId,
            @Valid @RequestBody NoticeRequest n) {
        access.require(user.id(), workspaceId, Permission.MANAGE_ASSETS);
        if ((n.serialFrom() == null) != (n.serialTo() == null)) {
            throw Errors.badRequest("Give both ends of the serial range, or neither");
        }
        return db.sql("""
                insert into recall_notice (workspace_id, title, authority, announced_on, brand, model, serial_from,
                    serial_to, risk, recommended_action, source_url, checked_on)
                values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?) returning\s""" + NOTICE)
                .params(workspaceId, n.title(), n.authority(), n.announcedOn(), n.brand(), n.model(),
                        n.serialFrom(), n.serialTo(), n.risk(), n.recommendedAction(), n.sourceUrl(),
                        LocalDate.now(ZoneOffset.UTC))
                .query(Notice.class).single();
    }

    @DeleteMapping("/{recallId}") @ResponseStatus(HttpStatus.NO_CONTENT)
    void remove(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId,
            @PathVariable UUID recallId) {
        access.require(user.id(), workspaceId, Permission.MANAGE_ASSETS);
        if (db.sql("delete from recall_notice where id = ? and workspace_id = ?")
                .params(recallId, workspaceId).update() == 0) {
            throw Errors.notFound("Notice not found");
        }
    }

    /** Brand and model must both match. A similar brand alone is never enough. */
    @GetMapping("/matches")
    List<Match> matches(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId) {
        access.require(user.id(), workspaceId, Permission.READ_ASSETS);
        return db.sql("""
                select n.id as recall_id, n.title, n.authority, n.risk, n.recommended_action, n.source_url,
                    n.checked_on, n.serial_from, n.serial_to, a.id as asset_id, a.name as asset_name,
                    a.serial_number, v.status as review_status, v.note as review_note
                from recall_notice n
                    join asset a on a.workspace_id = n.workspace_id and a.archived_at is null
                        and lower(a.model) = lower(n.model)
                        and (lower(a.brand) = lower(n.brand) or lower(a.manufacturer) = lower(n.brand))
                    left join recall_review v on v.recall_id = n.id and v.asset_id = a.id
                where n.workspace_id = ? order by n.announced_on desc, a.name""")
                .param(workspaceId).query(Candidate.class).list().stream()
                .flatMap(c -> match(c).stream())
                .toList();
    }

    @PutMapping("/{recallId}/assets/{assetId}") @ResponseStatus(HttpStatus.NO_CONTENT)
    void review(@AuthenticationPrincipal AuthUser user, @PathVariable UUID workspaceId, @PathVariable UUID recallId,
            @PathVariable UUID assetId, @Valid @RequestBody Review body) {
        assets.require(user.id(), workspaceId, assetId, Permission.WRITE_ASSETS);
        if (matches(user, workspaceId).stream()
                .noneMatch(m -> m.recallId().equals(recallId) && m.assetId().equals(assetId))) {
            throw Errors.notFound("That asset does not match this notice");
        }
        db.sql("""
                insert into recall_review (recall_id, asset_id, status, note, reviewed_by_id)
                values (?, ?, ?, ?, ?) on conflict (recall_id, asset_id) do update set status = excluded.status,
                    note = excluded.note, reviewed_by_id = excluded.reviewed_by_id, reviewed_at = now()""")
                .params(recallId, assetId, body.status().name(), Text.clean(body.note()), user.id())
                .update();
    }

    /** Empty when the serial number is known to be outside the recalled range. */
    private static java.util.Optional<Match> match(Candidate c) {
        var confidence = "POSSIBLE";
        var reason = "Brand and model match. The notice gives no serial range.";
        if (c.serialFrom() != null) {
            var inside = inRange(c.serialNumber(), c.serialFrom(), c.serialTo());
            if (inside == null) {
                reason = "Brand and model match. Compare the serial number with the range " + c.serialFrom()
                        + " to " + c.serialTo() + ".";
            } else if (inside) {
                confidence = "EXACT";
                reason = "Brand, model and serial number match.";
            } else {
                return java.util.Optional.empty();
            }
        }
        return java.util.Optional.of(new Match(c.recallId(), c.title(), c.authority(), c.risk(),
                c.recommendedAction(), c.sourceUrl(), c.checkedOn(), c.assetId(), c.assetName(), c.serialNumber(),
                confidence, reason, c.reviewStatus(), c.reviewNote()));
    }

    /** Null when the three serials do not share a shape, so comparing them would be guesswork. */
    static Boolean inRange(String serial, String from, String to) {
        if (serial == null) return null;
        var value = serial.toUpperCase(java.util.Locale.ROOT);
        var low = from.toUpperCase(java.util.Locale.ROOT);
        var high = to.toUpperCase(java.util.Locale.ROOT);
        var shape = shape(value);
        if (!shape.equals(shape(low)) || !shape.equals(shape(high))) return null;
        return value.compareTo(low) >= 0 && value.compareTo(high) <= 0;
    }

    private static String shape(String serial) {
        return serial.replaceAll("[0-9]", "0");
    }
}
