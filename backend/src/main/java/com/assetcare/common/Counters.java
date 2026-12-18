package com.assetcare.common;

import java.time.Duration;

/** Counts that expire, behind the request limit and the sign-in throttle. */
public interface Counters {
    /** Adds one and returns the total. The window starts with the first hit. */
    long hit(String key, Duration window);

    long count(String key);

    void clear(String key);
}
