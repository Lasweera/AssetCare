package com.assetcare.common;

import io.lettuce.core.RedisClient;
import io.lettuce.core.RedisException;
import io.lettuce.core.RedisURI;
import io.lettuce.core.ScriptOutputType;
import io.lettuce.core.api.StatefulRedisConnection;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;
import java.util.function.Function;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Shared by every instance. While Redis cannot be reached each instance counts for itself, so limits still apply
 * and nobody is locked out by an outage.
 */
class RedisCounters implements Counters, AutoCloseable {
    private static final Logger log = LoggerFactory.getLogger(RedisCounters.class);
    // In one step, so a counter can never be left without an expiry.
    private static final String HIT = """
            local n = redis.call('INCR', KEYS[1])
            if n == 1 then redis.call('PEXPIRE', KEYS[1], ARGV[1]) end
            return n""";

    private final RedisClient client;
    private final Counters fallback = new MemoryCounters();
    private StatefulRedisConnection<String, String> connection;
    private volatile long retryAt;

    RedisCounters(String url) {
        var uri = RedisURI.create(url);
        uri.setTimeout(Duration.ofSeconds(1));
        client = RedisClient.create(uri);
    }

    @Override
    public long hit(String key, Duration window) {
        return ask(c -> c.sync().<Long>eval(HIT, ScriptOutputType.INTEGER, new String[] {name(key)},
                Long.toString(window.toMillis())), () -> fallback.hit(key, window));
    }

    @Override
    public long count(String key) {
        return ask(c -> {
            var value = c.sync().get(name(key));
            return value == null ? 0L : Long.parseLong(value);
        }, () -> fallback.count(key));
    }

    @Override
    public void clear(String key) {
        fallback.clear(key);
        ask(c -> c.sync().del(name(key)), () -> 0L);
    }

    private long ask(Function<StatefulRedisConnection<String, String>, Long> command,
            java.util.function.LongSupplier otherwise) {
        // After a failure, leave Redis alone for a while instead of making every request wait for it.
        if (System.currentTimeMillis() < retryAt) return otherwise.getAsLong();
        try {
            return command.apply(connection());
        } catch (RedisException e) {
            retryAt = System.currentTimeMillis() + 10_000;
            log.warn("Redis is unavailable, counting in memory: {}", e.getMessage());
            return otherwise.getAsLong();
        }
    }

    private synchronized StatefulRedisConnection<String, String> connection() {
        if (connection == null) connection = client.connect();
        return connection;
    }

    /** Keys can hold an email or client address, so only their digest is stored. */
    private static String name(String key) {
        try {
            return "assetcare:" + HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(key.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    @Override
    public void close() {
        client.shutdown();
    }
}
