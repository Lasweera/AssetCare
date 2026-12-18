package com.assetcare.common;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
class CounterConfig {
    /** Redis when app.redis.url is set, needed once there is more than one instance. */
    @Bean
    Counters counters(@Value("${app.redis.url:}") String url) {
        return url.isBlank() ? new MemoryCounters() : new RedisCounters(url.strip());
    }
}
