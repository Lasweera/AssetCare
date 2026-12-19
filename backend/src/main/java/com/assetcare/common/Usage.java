package com.assetcare.common;

import jakarta.annotation.PreDestroy;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.LongAdder;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Daily totals of how the service is used and how often it fails. Only a name and a number are
 * kept: nothing says who did what. Counted in memory and written once a minute.
 */
@Component
public class Usage {
    private final Map<String, LongAdder> waiting = new ConcurrentHashMap<>();
    private final JdbcClient db;

    Usage(JdbcClient db) {
        this.db = db;
    }

    public void add(String name) {
        waiting.computeIfAbsent(name, k -> new LongAdder()).increment();
    }

    @Scheduled(fixedDelayString = "${app.usage-flush-ms:60000}")
    @PreDestroy
    public void flush() {
        waiting.forEach((name, adder) -> {
            var n = adder.sumThenReset();
            if (n == 0) return;
            db.sql("""
                    insert into usage_count (day, name, total) values (current_date, ?, ?)
                    on conflict (day, name) do update set total = usage_count.total + excluded.total""")
                    .params(name, n).update();
        });
    }
}
