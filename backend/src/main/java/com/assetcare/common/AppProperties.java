package com.assetcare.common;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/** Validated at startup, so missing configuration fails early. */
@Validated
@ConfigurationProperties("app")
public record AppProperties(
        @NotBlank @Size(min = 32) String jwtSecret,
        @NotBlank String webOrigin,
        @NotBlank String mailFrom,
        @NotBlank String storageDir,
        boolean cookieSecure,
        int rateLimit,
        int authRateLimit,
        @NotBlank @Size(min = 32) String dataKey) {}
