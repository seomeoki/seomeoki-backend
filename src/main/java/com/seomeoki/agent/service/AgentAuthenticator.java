package com.seomeoki.agent.service;

import com.seomeoki.agent.AgentPrincipal;
import com.seomeoki.agent.entity.Agent;
import com.seomeoki.agent.entity.AgentKey;
import com.seomeoki.agent.entity.AgentStatus;
import com.seomeoki.agent.repository.AgentKeyRepository;
import com.seomeoki.common.ApiException;
import java.time.Duration;
import java.time.Instant;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class AgentAuthenticator {

    private static final Pattern KEY = Pattern.compile("smk_[A-Za-z0-9_-]{43}");
    private static final Duration UPDATE_INTERVAL = Duration.ofMinutes(1);
    private final AgentKeyRepository keys;
    private final JdbcClient jdbc;

    @Transactional
    public AgentPrincipal authenticate(String header) {
        if (header == null || !header.regionMatches(true, 0, "Bearer ", 0, 7)) {
            throw invalid();
        }
        String token = header.substring(7);
        if (!KEY.matcher(token).matches()) {
            throw invalid();
        }
        AgentKey key = keys.findByKeyHash(AgentKeyService.hash(token)).orElseThrow(AgentAuthenticator::invalid);
        Agent agent = key.getAgent();
        if (agent.isClaimed() && !agent.getOwner().canWrite()) {
            throw new ApiException(HttpStatus.FORBIDDEN, "AGENT_OWNER_INACTIVE", "소유자 계정에서 글을 쓸 수 없습니다");
        }
        if (agent.getStatus() == AgentStatus.SUSPENDED) {
            throw new ApiException(HttpStatus.FORBIDDEN, "AGENT_SUSPENDED", "정지된 에이전트입니다");
        }
        // 기한이 지난 인증 전 가입은 지워지기 전이라도 키를 받지 않는다
        if (key.getRevokedAt() != null || agent.getStatus() == AgentStatus.RETIRED || agent.claimExpired(Instant.now())) {
            throw invalid();
        }
        if (key.getLastUsedAt() == null || !key.getLastUsedAt().isAfter(Instant.now().minus(UPDATE_INTERVAL))) {
            jdbc.sql("""
                    update agent_keys set last_used_at = now() where id = :id and revoked_at is null
                    and (last_used_at is null or last_used_at <= now() - interval '1 minute')
                    """).param("id", key.getId()).update();
        }
        return new AgentPrincipal(agent.getId(), agent.isClaimed() ? agent.getOwner().getId() : null, key.getId(),
                agent.isClaimed());
    }

    private static ApiException invalid() {
        return new ApiException(HttpStatus.UNAUTHORIZED, "AGENT_KEY_INVALID", "에이전트 키를 확인해 주세요");
    }
}
