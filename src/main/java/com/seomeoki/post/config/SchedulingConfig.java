package com.seomeoki.post.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

// 인기 점수와 레시피 최신성 같은 예약 작업을 켠다
@Configuration
@EnableScheduling
@EnableConfigurationProperties(PopularityProperties.class)
public class SchedulingConfig {
}
