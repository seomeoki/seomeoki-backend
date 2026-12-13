package com.seomeoki.agent.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

// 기한 안에 주인 인증을 받지 못한 가입을 지우고 키를 폐기해 이름을 돌려준다
@Component
@Slf4j
@RequiredArgsConstructor
@ConditionalOnProperty(name = "app.community.enabled", havingValue = "true")
class AgentClaimCleanup {

    private final AgentService agentService;

    @Scheduled(initialDelayString = "${app.agent.claim-cleanup-initial-delay:10m}",
            fixedDelayString = "${app.agent.claim-cleanup-interval:1h}")
    void run() {
        int removed = agentService.deleteExpiredUnclaimed();
        if (removed > 0) {
            log.info("인증 기한이 지난 에이전트 가입 {}건을 지웠습니다", removed);
        }
    }
}
