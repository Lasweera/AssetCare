package com.assetcare.notification;

import com.assetcare.common.Errors;
import com.assetcare.common.Translator;
import com.assetcare.security.AuthUser;
import com.assetcare.workspace.AccessService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.time.OffsetDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** A person's own notifications. Nobody sees anyone else's. */
@RestController
@RequestMapping("/api/v1")
class NotificationController {
    record Item(UUID id, String type, String category, String title, String body, UUID workspaceId, UUID assetId,
            OffsetDateTime readAt, OffsetDateTime createdAt) {}

    record Inbox(long unread, List<Item> items) {}

    /** push is left as it was when not sent. */
    record Preference(@NotNull Category category, boolean inApp, boolean email, Boolean push) {}

    record Settings(@NotNull @Min(1) @Max(365) Integer remindDaysBefore, @Min(0) @Max(23) Integer quietFrom,
            @Min(0) @Max(23) Integer quietTo, @NotNull List<@Valid @NotNull Preference> categories,
            @NotNull List<@NotNull UUID> mutedWorkspaces) {}

    private record Timing(int remindDaysBefore, Integer quietFrom, Integer quietTo) {}

    private final JdbcClient db;
    private final AccessService access;
    private final Notifier notifier;
    private final Translator translator;

    NotificationController(JdbcClient db, AccessService access, Notifier notifier, Translator translator) {
        this.translator = translator;
        this.db = db;
        this.access = access;
        this.notifier = notifier;
    }

    @GetMapping("/notifications")
    Inbox inbox(@AuthenticationPrincipal AuthUser user, @RequestParam(defaultValue = "false") boolean unread,
            @RequestParam(defaultValue = "0") int page,
            @RequestHeader(value = "Accept-Language", required = false) String language) {
        // Losing access to a workspace also hides what it said.
        var mine = """
                from notification n where n.user_id = :user and n.in_app
                    and exists (select 1 from workspace_member m where m.workspace_id = n.workspace_id
                        and m.user_id = n.user_id and not m.suspended)""";
        var count = db.sql("select count(*) " + mine + " and n.read_at is null")
                .param("user", user.id()).query(Long.class).single();
        var items = db.sql("""
                select n.id, n.type, n.category, n.title, n.body, n.workspace_id, n.asset_id, n.read_at, n.created_at
                """ + mine + (unread ? " and n.read_at is null" : "")
                + " order by n.created_at desc, n.id limit 50 offset :offset")
                .param("user", user.id()).param("offset", Math.clamp(page, 0, 1000) * 50)
                .query(Item.class).list();
        return new Inbox(count, items.stream()
                .map(i -> new Item(i.id(), i.type(), i.category(), translator.translate(language, i.title()),
                        translator.translate(language, i.body()), i.workspaceId(), i.assetId(), i.readAt(),
                        i.createdAt()))
                .toList());
    }

    /** Also run by the schedule; here so a person need not wait for it. */
    @PostMapping("/notifications/refresh") @ResponseStatus(HttpStatus.NO_CONTENT)
    @com.assetcare.common.RateLimited
    void refresh(@AuthenticationPrincipal AuthUser user) {
        notifier.remind();
    }

    @PostMapping("/notifications/{id}/read") @ResponseStatus(HttpStatus.NO_CONTENT)
    void read(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id) {
        if (db.sql("update notification set read_at = coalesce(read_at, now()) where id = ? and user_id = ?")
                .params(id, user.id()).update() == 0) {
            throw Errors.notFound("Notification not found");
        }
    }

    @PostMapping("/notifications/read-all") @ResponseStatus(HttpStatus.NO_CONTENT)
    void readAll(@AuthenticationPrincipal AuthUser user) {
        db.sql("update notification set read_at = now() where user_id = ? and read_at is null")
                .param(user.id()).update();
    }

    @GetMapping("/notification-settings")
    Settings settings(@AuthenticationPrincipal AuthUser user) {
        var timing = db.sql("""
                select remind_days_before, quiet_from, quiet_to from notification_setting where user_id = ?""")
                .param(user.id()).query(Timing.class).optional().orElse(new Timing(30, null, null));
        var chosen = db.sql("select category, in_app, email, push from notification_preference where user_id = ?")
                .param(user.id()).query(Preference.class).list();
        var categories = Arrays.stream(Category.values())
                .map(c -> chosen.stream().filter(p -> p.category() == c).findFirst()
                        .orElse(new Preference(c, true, c.emailByDefault, true)))
                .toList();
        var muted = db.sql("select workspace_id from workspace_mute where user_id = ?")
                .param(user.id()).query(UUID.class).list();
        return new Settings(timing.remindDaysBefore(), timing.quietFrom(), timing.quietTo(), categories, muted);
    }

    @PutMapping("/notification-settings") @Transactional
    public Settings save(@AuthenticationPrincipal AuthUser user, @Valid @RequestBody Settings body) {
        if (body.quietFrom() == null != (body.quietTo() == null)) {
            throw Errors.badRequest("Set both quiet hours or neither");
        }
        db.sql("""
                insert into notification_setting (user_id, remind_days_before, quiet_from, quiet_to)
                values (?, ?, ?, ?) on conflict (user_id) do update set remind_days_before = excluded.remind_days_before,
                    quiet_from = excluded.quiet_from, quiet_to = excluded.quiet_to""")
                .params(user.id(), body.remindDaysBefore(), body.quietFrom(), body.quietTo()).update();
        for (var p : body.categories()) {
            db.sql("""
                    insert into notification_preference (user_id, category, in_app, email, push)
                    values (:user, :category, :inApp, :email, coalesce(cast(:push as boolean), true))
                    on conflict (user_id, category) do update set in_app = excluded.in_app, email = excluded.email,
                        push = coalesce(cast(:push as boolean), notification_preference.push)""")
                    .param("user", user.id()).param("category", p.category().name()).param("inApp", p.inApp())
                    .param("email", p.email()).param("push", p.push()).update();
        }
        db.sql("delete from workspace_mute where user_id = ?").param(user.id()).update();
        for (var workspaceId : body.mutedWorkspaces()) {
            access.require(user.id(), workspaceId);
            db.sql("insert into workspace_mute (user_id, workspace_id) values (?, ?) on conflict do nothing")
                    .params(user.id(), workspaceId).update();
        }
        return settings(user);
    }
}
