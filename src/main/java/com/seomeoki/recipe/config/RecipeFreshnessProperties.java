package com.seomeoki.recipe.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

// staleAfter가 지나면 다시 확인 필요, 최근 써봤어요 failStreak개가 연달아 실패하면 지금은 안 될 수 있음
@ConfigurationProperties("app.recipe-freshness")
public record RecipeFreshnessProperties(Duration staleAfter, int failStreak, String cron) {

    @Configuration
    @EnableConfigurationProperties(RecipeFreshnessProperties.class)
    static class Config {
    }
}
