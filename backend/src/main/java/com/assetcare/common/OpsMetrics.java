package com.assetcare.common;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** What the built-in request and database metrics cannot see. Alert on any of these rising. */
@Component
class OpsMetrics {
    OpsMetrics(MeterRegistry registry, JdbcClient db) {
        gauge(registry, db, "assetcare.webhooks.failed",
                "select count(*) from webhook_delivery where status = 'FAILED'");
        gauge(registry, db, "assetcare.webhooks.pending",
                "select count(*) from webhook_delivery where status = 'PENDING'");
        gauge(registry, db, "assetcare.auth.login_failures_last_hour",
                "select count(*) from audit_log where action = 'auth.login_failed' and created_at > now() - interval '1 hour'");
        gauge(registry, db, "assetcare.storage.bytes", "select coalesce(sum(size_bytes), 0) from document_version");
    }

    private static void gauge(MeterRegistry registry, JdbcClient db, String name, String sql) {
        Gauge.builder(name, () -> db.sql(sql).query(Long.class).single()).register(registry);
    }
}
