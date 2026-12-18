package com.assetcare.common;

import java.util.ArrayList;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;

/** Refuses to start in production with a development setting left on. */
@Configuration
@Profile("prod")
class ProductionCheck {
    ProductionCheck(AppProperties properties, Environment env) {
        var problems = new ArrayList<String>();
        if (!properties.cookieSecure()) problems.add("COOKIE_SECURE must be true");
        if (!properties.webOrigin().startsWith("https://")) problems.add("WEB_ORIGIN must be https");
        if (properties.dataKey().equals(properties.jwtSecret())) problems.add("DATA_KEY must differ from JWT_ACCESS_SECRET");
        if (env.getProperty("API_DOCS", Boolean.class, false)) problems.add("API_DOCS must be off");
        if (env.getProperty("app.webhooks-allow-local", Boolean.class, false)) {
            problems.add("app.webhooks-allow-local must be off");
        }
        if ("assetcare_dev".equals(env.getProperty("spring.datasource.password"))) {
            problems.add("DB_PASSWORD is the development password");
        }
        if (!problems.isEmpty()) throw new IllegalStateException("Unsafe production configuration: " + problems);
    }
}
