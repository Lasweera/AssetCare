package com.assetcare.notification;

import com.assetcare.asset.AssetEventRecorded;
import com.assetcare.mail.MailService;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * One row per person per thing worth knowing. The dedupe key stops a reminder repeating, so the
 * checks can run as often as liked. Only people who may read a workspace's assets are told.
 */
@Component
class Notifier {
    /** Who hears about a workspace, honouring their preferences and mutes. */
    private static final String INSERT = """
            insert into notification (user_id, workspace_id, asset_id, type, category, title, body, dedupe_key,
                in_app, email_pending)
            select m.user_id, t.workspace_id, t.asset_id, t.type, :category, t.title, t.body, t.key,
                coalesce(p.in_app, true), coalesce(p.email, :emailDefault)
            from (%s) t(workspace_id, asset_id, type, title, body, key, extra)
                join workspace_member m on m.workspace_id = t.workspace_id and not m.suspended and m.role <> 'STAFF'
                    and m.limit_location_id is null and m.limit_department_id is null
                join users u on u.id = m.user_id and u.status = 'ACTIVE'
                left join notification_preference p on p.user_id = m.user_id and p.category = :category
                left join notification_setting s on s.user_id = m.user_id
            where not exists (select 1 from workspace_mute q
                    where q.user_id = m.user_id and q.workspace_id = t.workspace_id)
                and (coalesce(p.in_app, true) or coalesce(p.email, :emailDefault)) %s
            on conflict (user_id, dedupe_key) do nothing""";

    /** Each source yields workspace_id, asset_id, type, title, body, key and the date that is due. */
    private record Source(Category category, String sql) {}

    private static final List<Source> DUE = List.of(
            new Source(Category.WARRANTY, """
                    select a.workspace_id, a.id as asset_id, 'warranty.expiring' as type, 'Warranty ending soon' as title,
                        a.name || ': ' || w.name || ' ends on ' || w.ends_on as body,
                        'warranty:' || w.id || ':' || w.ends_on as key, w.ends_on as due
                    from warranty w join asset a on a.id = w.asset_id and a.workspace_id = w.workspace_id
                    where a.archived_at is null and w.ends_on >= current_date"""),
            new Source(Category.WARRANTY, """
                    select a.workspace_id, a.id, 'warranty.expired', 'Warranty ended',
                        a.name || ': ' || w.name || ' ended on ' || w.ends_on, 'warranty-ended:' || w.id, w.ends_on
                    from warranty w join asset a on a.id = w.asset_id and a.workspace_id = w.workspace_id
                    where a.archived_at is null and w.ends_on between current_date - 7 and current_date - 1"""),
            new Source(Category.WARRANTY, """
                    select a.workspace_id, a.id, 'insurance.expiring', 'Insurance ending soon',
                        a.name || ': cover ends on ' || i.insured_until,
                        'insurance:' || a.id || ':' || i.insured_until, i.insured_until
                    from asset_insurance i join asset a on a.id = i.asset_id and a.workspace_id = i.workspace_id
                    where a.archived_at is null and i.insured_until >= current_date"""),
            new Source(Category.MAINTENANCE, """
                    select a.workspace_id, a.id, lower(p.purpose) || '.due', initcap(p.purpose) || ' due',
                        a.name || ': ' || p.title || ' is due on ' || p.next_due_on,
                        'plan:' || p.id || ':' || p.next_due_on, p.next_due_on
                    from maintenance_plan p join asset a on a.id = p.asset_id and a.workspace_id = p.workspace_id
                    where a.archived_at is null and p.active and p.next_due_on >= current_date"""),
            new Source(Category.MAINTENANCE, """
                    select a.workspace_id, a.id, lower(p.purpose) || '.overdue', initcap(p.purpose) || ' overdue',
                        a.name || ': ' || p.title || ' was due on ' || p.next_due_on,
                        'overdue:' || p.id || ':' || p.next_due_on, p.next_due_on
                    from maintenance_plan p join asset a on a.id = p.asset_id and a.workspace_id = p.workspace_id
                    where a.archived_at is null and p.active and p.next_due_on < current_date"""),
            new Source(Category.DOCUMENT, """
                    select a.workspace_id, a.id, 'warranty.document_missing', 'Warranty document missing',
                        a.name || ': ' || w.name || ' has no document attached', 'warranty-doc:' || w.id, current_date
                    from warranty w join asset a on a.id = w.asset_id and a.workspace_id = w.workspace_id
                    where a.archived_at is null and w.document_id is null
                        and (w.ends_on is null or w.ends_on >= current_date)
                        and w.created_at < now() - interval '1 day'"""),
            new Source(Category.DOCUMENT, """
                    select a.workspace_id, a.id, 'document.expiring', 'Document expiring',
                        a.name || ': ' || d.title || ' expires on ' || d.expires_on,
                        'document:' || d.id || ':' || d.expires_on, d.expires_on
                    from document d join asset a on a.id = d.asset_id and a.workspace_id = d.workspace_id
                    where a.archived_at is null and d.deleted_at is null and d.expires_on >= current_date"""),
            new Source(Category.BUSINESS, """
                    select d.workspace_id, null::uuid, 'audit.due', 'Inventory audit due',
                        d.name || ' is scheduled for ' || d.scheduled_on, 'audit:' || d.id, d.scheduled_on
                    from asset_audit d where d.completed_at is null and d.scheduled_on is not null"""));

    private record Mail(UUID id, String email, String title, String body, String timeZone, Integer quietFrom,
            Integer quietTo) {}

    private final JdbcClient db;
    private final MailService mail;

    Notifier(JdbcClient db, MailService mail) {
        this.db = db;
        this.mail = mail;
    }

    /** Hourly, so a reminder set today arrives today. */
    @Scheduled(cron = "0 5 * * * *")
    void remind() {
        for (var source : DUE) {
            db.sql(INSERT.formatted(source.sql(), "and t.extra <= current_date + coalesce(s.remind_days_before, 30)"))
                    .param("category", source.category().name())
                    .param("emailDefault", source.category().emailByDefault)
                    .update();
        }
    }

    /** Things that just happened. The person who did it is not told. */
    @EventListener
    void onEvent(AssetEventRecorded event) {
        var category = switch (event.type().substring(0, event.type().indexOf('.'))) {
            case "repair" -> Category.REPAIR;
            case "claim" -> Category.WARRANTY;
            case "maintenance" -> event.type().equals("maintenance.completed") ? Category.MAINTENANCE : null;
            case "ownership" -> Category.TRANSFER;
            case "movement", "assignment" -> Category.BUSINESS;
            default -> null;
        };
        if (category == null) return;
        var source = """
                select a.workspace_id, a.id as asset_id, :type as type, :title as title,
                    a.name || ': ' || e.summary as body, 'event:' || e.id as key, e.actor_id
                from asset_event e join asset a on a.id = e.asset_id where e.id = :event""";
        var words = event.type().replace('.', ' ').replace('_', ' ');
        db.sql(INSERT.formatted(source, "and m.user_id is distinct from t.extra"))
                .param("category", category.name())
                .param("emailDefault", category.emailByDefault)
                .param("type", event.type())
                .param("title", Character.toUpperCase(words.charAt(0)) + words.substring(1))
                .param("event", event.eventId())
                .update();
    }

    @Scheduled(fixedDelayString = "${app.notification-mail-ms:60000}")
    void sendMail() {
        var due = db.sql("""
                select n.id, u.email, n.title, n.body, u.time_zone, s.quiet_from, s.quiet_to
                from notification n join users u on u.id = n.user_id and u.status = 'ACTIVE'
                    left join notification_setting s on s.user_id = n.user_id
                where n.email_pending order by n.created_at limit 200""")
                .query(Mail.class).list();
        for (var message : due) {
            if (quiet(message)) continue;
            // Claimed first: a mail may be lost in a crash, but is never sent twice.
            if (db.sql("update notification set email_pending = false where id = ? and email_pending")
                    .param(message.id()).update() == 1) {
                mail.send(message.email(), message.title() + " - AssetCare", message.body());
            }
        }
    }

    private static boolean quiet(Mail message) {
        if (message.quietFrom() == null || message.quietTo() == null) return false;
        int hour = Instant.now().atZone(ZoneId.of(message.timeZone())).getHour();
        return quietAt(hour, message.quietFrom(), message.quietTo());
    }

    static boolean quietAt(int hour, int from, int to) {
        // The window may run over midnight, such as 22 to 7.
        return from <= to ? hour >= from && hour < to : hour >= from || hour < to;
    }
}
