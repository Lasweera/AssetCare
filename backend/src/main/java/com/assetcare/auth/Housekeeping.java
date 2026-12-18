package com.assetcare.auth;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Data that has served its purpose is not kept. */
@Component
class Housekeeping {
    private final JdbcClient db;

    Housekeeping(JdbcClient db) {
        this.db = db;
    }

    @Scheduled(cron = "0 37 3 * * *")
    void purge() {
        db.sql("delete from auth_token where expires_at < now() - interval '30 days'").update();
        db.sql("""
                delete from session where expires_at < now() - interval '30 days'
                    or revoked_at < now() - interval '30 days'""").update();
        db.sql("delete from webhook_delivery where status <> 'PENDING' and created_at < now() - interval '30 days'")
                .update();
    }
}
