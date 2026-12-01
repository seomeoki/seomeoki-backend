package com.seomeoki.post.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("app.popularity")
public record PopularityProperties(int triedSuccessWeight, int commentWeight, int saveWeight, int likeWeight,
        Duration refreshInterval) {
}
