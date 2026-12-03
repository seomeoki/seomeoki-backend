package com.seomeoki.file.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("app.storage")
public record StorageProperties(String endpoint, String internalEndpoint, String region, String bucket, String accessKey, String secretKey,
        String publicUrl) {
}
