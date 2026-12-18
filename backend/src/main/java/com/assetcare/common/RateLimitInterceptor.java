package com.assetcare.common;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.time.Duration;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.HandlerInterceptor;

/** Fixed one-minute window per client address. */
@Component
class RateLimitInterceptor implements HandlerInterceptor {
    private static final Duration WINDOW = Duration.ofMinutes(1);

    private final Counters counters;
    private final AppProperties properties;

    RateLimitInterceptor(Counters counters, AppProperties properties) {
        this.counters = counters;
        this.properties = properties;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        hit("rate " + request.getRemoteAddr(), properties.rateLimit());
        if (handler instanceof HandlerMethod method && method.hasMethodAnnotation(RateLimited.class)) {
            hit("rate " + request.getRemoteAddr() + " " + method.getMethod().getName(), properties.authRateLimit());
        }
        return true;
    }

    private void hit(String key, int limit) {
        if (counters.hit(key, WINDOW) > limit) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "Too many requests");
        }
    }
}
