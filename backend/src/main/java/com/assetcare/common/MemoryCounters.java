package com.assetcare.common;

import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.ConcurrentHashMap;

/** Held by this instance only. */
class MemoryCounters implements Counters {
    private record Window(Instant ends, long count) {}

    private final ConcurrentHashMap<String, Window> windows = new ConcurrentHashMap<>();
    private volatile long sweptMinute;

    @Override
    public long hit(String key, Duration window) {
        var now = Instant.now();
        var minute = now.getEpochSecond() / 60;
        if (minute != sweptMinute) {
            sweptMinute = minute;
            windows.values().removeIf(w -> w.ends().isBefore(now));
        }
        return windows.compute(key, (k, old) -> old == null || old.ends().isBefore(now)
                ? new Window(now.plus(window), 1) : new Window(old.ends(), old.count() + 1)).count();
    }

    @Override
    public long count(String key) {
        var window = windows.get(key);
        return window == null || window.ends().isBefore(Instant.now()) ? 0 : window.count();
    }

    @Override
    public void clear(String key) {
        windows.remove(key);
    }
}
