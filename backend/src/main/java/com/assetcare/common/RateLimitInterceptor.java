package com.assetcare.common;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.HandlerInterceptor;

/** Fixed one-minute window per client address. */
@Component
class RateLimitInterceptor implements HandlerInterceptor {
    private record Window(long minute, int count) {}

    private final ConcurrentHashMap<String, Window> windows = new ConcurrentHashMap<>();
    private final AppProperties properties;
    private volatile long sweptMinute;

    RateLimitInterceptor(AppProperties properties) {
        this.properties = properties;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        long minute = System.currentTimeMillis() / 60_000;
        if (minute != sweptMinute) {
            sweptMinute = minute;
            windows.values().removeIf(window -> window.minute() < minute);
        }
        hit(request.getRemoteAddr(), minute, properties.rateLimit());
        if (handler instanceof HandlerMethod method && method.hasMethodAnnotation(RateLimited.class)) {
            hit(request.getRemoteAddr() + " " + method.getMethod().getName(), minute, properties.authRateLimit());
        }
        return true;
    }

    private void hit(String key, long minute, int limit) {
        var window = windows.compute(key, (k, old) ->
                old == null || old.minute() != minute ? new Window(minute, 1) : new Window(minute, old.count() + 1));
        if (window.count() > limit) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "Too many requests");
        }
    }
}
