package com.assetcare.common;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.UUID;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
class WebConfig implements WebMvcConfigurer {
    private final RateLimitInterceptor rateLimit;

    WebConfig(RateLimitInterceptor rateLimit) {
        this.rateLimit = rateLimit;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(rateLimit).addPathPatterns("/api/v1/**");
    }

    private static final long MAX_BODY = 1024 * 1024;

    /** First, so refusals carry an id too. File uploads have their own limit. */
    @Bean
    @Order(Ordered.HIGHEST_PRECEDENCE)
    OncePerRequestFilter requestId() {
        return new OncePerRequestFilter() {
            @Override
            protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
                    throws ServletException, IOException {
                var id = UUID.randomUUID().toString();
                response.setHeader("X-Request-Id", id);
                var type = request.getContentType();
                if ((type == null || !type.startsWith("multipart/")) && request.getContentLengthLong() > MAX_BODY) {
                    response.sendError(413);
                    return;
                }
                try (var ignored = MDC.putCloseable("requestId", id)) {
                    chain.doFilter(request, response);
                }
            }
        };
    }
}
