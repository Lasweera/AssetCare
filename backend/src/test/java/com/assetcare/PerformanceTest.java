package com.assetcare;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Blueprint targets: 95th percentile under 500 ms for reads and 800 ms for writes, with 20
 * callers against 20,000 assets. Measures this machine, not production.
 */
@Tag("perf")
class PerformanceTest extends ApiTestSupport {
    private static final int CALLERS = 20;
    private static final int CALLS = 200;

    @Test
    void meetsResponseTargets() throws Exception {
        var owner = signUp("owner@example.com");
        var ws = call("GET", "/workspaces", owner.access(), null).body().get(0).get("id").asString();
        var workspace = UUID.fromString(ws);
        var userId = jdbc.sql("select id from users").query(UUID.class).single();
        jdbc.sql("""
                insert into asset (workspace_id, name, brand, serial_number, created_by_id, public_code)
                select ?, 'Asset ' || i, 'Brand ' || (i % 50), 'SN-' || i, ?, 'P' || i from generate_series(1, 20000) i""")
                .params(workspace, userId).update();
        jdbc.sql("""
                insert into asset_event (asset_id, workspace_id, actor_id, type, summary, occurred_at)
                select a.id, a.workspace_id, ?, 'asset.updated', 'Seeded', now() from asset a, generate_series(1, 5)""")
                .param(userId).update();
        jdbc.sql("analyze").update();
        var asset = jdbc.sql("select id from asset limit 1").query(UUID.class).single();
        var base = "/workspaces/" + ws;
        var reads = new String[] {
                "/assets", "/assets?search=Asset%2019999", "/assets/" + asset, "/assets/" + asset + "/timeline",
                "/dashboard", "/sync/changes"};
        var slow = new ArrayList<String>();
        for (var path : reads) {
            var p95 = measure(owner.access(), "GET", base + path, null, 200);
            if (p95 > 500) slow.add(path + " " + p95);
        }
        var write = measure(owner.access(), "POST", base + "/assets", Map.of("name", "New"), 201);
        if (write > 800) slow.add("POST /assets " + write);
        assertThat(slow).isEmpty();
    }

    private long measure(String token, String method, String path, Object body, int expected) throws Exception {
        try (var pool = Executors.newFixedThreadPool(CALLERS)) {
            var pending = new ArrayList<Future<Long>>();
            for (var i = 0; i < CALLS; i++) {
                pending.add(pool.submit(() -> {
                    var start = System.nanoTime();
                    var status = call(method, path, token, body).status();
                    assertThat(status).isEqualTo(expected);
                    return (System.nanoTime() - start) / 1_000_000;
                }));
            }
            var times = new long[CALLS];
            for (var i = 0; i < CALLS; i++) times[i] = pending.get(i).get();
            Arrays.sort(times);
            System.out.printf("PERF %s %s p50=%dms p95=%dms%n", method, path.replaceAll("/workspaces/[^/]+", ""),
                    times[CALLS / 2], times[CALLS * 95 / 100]);
            return times[CALLS * 95 / 100];
        }
    }
}
