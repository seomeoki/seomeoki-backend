package com.seomeoki.common;

import java.util.Map;
import org.springframework.boot.context.properties.ConfigurationProperties;

// 동작별 회원 한 명의 분당 허용 횟수. 키는 post, comment, report, upload
@ConfigurationProperties(prefix = "app.rate-limit")
public record RateLimitProperties(Map<String, Integer> perMinute) {
}
