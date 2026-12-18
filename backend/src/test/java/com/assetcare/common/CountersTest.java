package com.assetcare.common;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.time.Duration;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class CountersTest {
    private static void counts(Counters counters) throws InterruptedException {
        var key = "test " + UUID.randomUUID();
        var window = Duration.ofMillis(300);
        assertThat(counters.hit(key, window)).isEqualTo(1);
        assertThat(counters.hit(key, window)).isEqualTo(2);
        assertThat(counters.count(key)).isEqualTo(2);
        counters.clear(key);
        assertThat(counters.count(key)).isZero();
        counters.hit(key, window);
        Thread.sleep(400);
        assertThat(counters.count(key)).isZero();
    }

    @Test
    void inMemory() throws Exception {
        counts(new MemoryCounters());
    }

    @Test
    void inRedisAndSharedBetweenInstances() throws Exception {
        try (var socket = new Socket()) {
            socket.connect(new InetSocketAddress("127.0.0.1", 6380), 500);
        } catch (IOException e) {
            assumeTrue(false, "Redis is not running (docker compose up -d)");
        }
        try (var first = new RedisCounters("redis://127.0.0.1:6380");
                var second = new RedisCounters("redis://127.0.0.1:6380")) {
            counts(first);
            var key = "shared " + UUID.randomUUID();
            first.hit(key, Duration.ofSeconds(5));
            assertThat(second.hit(key, Duration.ofSeconds(5))).isEqualTo(2);
        }
    }

    @Test
    void stillCountsWhenRedisIsDown() {
        try (var counters = new RedisCounters("redis://127.0.0.1:1")) {
            assertThat(counters.hit("k", Duration.ofMinutes(1))).isEqualTo(1);
            assertThat(counters.hit("k", Duration.ofMinutes(1))).isEqualTo(2);
        }
    }
}
