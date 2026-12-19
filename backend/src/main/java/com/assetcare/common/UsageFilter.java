package com.assetcare.common;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/** Turns each request into the totals in {@link Usage}. The address is matched, never stored. */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 1)
class UsageFilter extends OncePerRequestFilter {
    private final Usage usage;

    UsageFilter(Usage usage) {
        this.usage = usage;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        boolean finished = false;
        try {
            chain.doFilter(request, response);
            finished = true;
        } finally {
            count(request, finished ? response.getStatus() : 500);
        }
    }

    private void count(HttpServletRequest request, int status) {
        var path = request.getRequestURI();
        if (!path.startsWith("/api/v1/")) return;
        var read = "GET".equals(request.getMethod());
        var ok = status < 400;
        usage.add("requests");
        if (status >= 500) usage.add("server_errors");
        // The phone sends its offline changes with this header.
        if (!read && request.getHeader("Idempotency-Key") != null) usage.add(ok ? "sync_ok" : "sync_failed");
        var type = request.getContentType();
        if (!ok && type != null && type.startsWith("multipart/") && path.contains("/documents")) {
            usage.add("upload_failures");
        }
        if (read && ok) {
            if (path.startsWith("/api/v1/qr/") || path.startsWith("/api/v1/public/passports/")) usage.add("qr_scans");
            if (path.endsWith("/timeline")) usage.add("timeline_views");
        }
    }
}
