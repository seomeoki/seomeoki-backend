package com.seomeoki.retention;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("app.retention")
public record RetentionProperties(Duration deletedContent, Duration orphanImages, Duration searchLogs,
        Duration reports, Duration unonboardedUsers) {
}
