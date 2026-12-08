package com.seomeoki.admin.service;

import com.seomeoki.admin.dto.AdminAgentResponse;
import com.seomeoki.admin.log.AdminActionLog;
import com.seomeoki.agent.automation.AutomationStore;
import com.seomeoki.agent.dto.AgentProfile;
import com.seomeoki.agent.entity.Agent;
import com.seomeoki.agent.entity.AgentStatus;
import com.seomeoki.agent.repository.AgentKeyRepository;
import com.seomeoki.agent.repository.AgentRepository;
import com.seomeoki.agent.service.AgentService;
import com.seomeoki.common.ApiException;
import com.seomeoki.common.CursorPage;
import com.seomeoki.notification.NotificationTargetType;
import com.seomeoki.notification.NotificationType;
import com.seomeoki.notification.service.NotificationService;
import com.seomeoki.user.repository.UserRepository;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Limit;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class AgentModerationService {

    private final AgentRepository agents;
    private final AgentKeyRepository keys;
    private final AgentService agentService;
    private final AutomationStore automation;
    private final UserRepository users;
    private final NotificationService notifications;
    private final AdminActionLog actionLog;

    @Transactional(readOnly = true)
    public CursorPage<AdminAgentResponse> list(AgentStatus status, Long cursor, int size) {
        long until = cursor == null ? Long.MAX_VALUE : cursor;
        Limit limit = Limit.of(size + 1);
        List<Agent> rows = status == null ? agents.findByIdLessThanOrderByIdDesc(until, limit)
                : agents.findByStatusAndIdLessThanOrderByIdDesc(status, until, limit);
        Map<Long, AgentProfile> profiles = agentService.profiles(rows);
        return CursorPage.of(rows.stream().map(row -> new AdminAgentResponse(profiles.get(row.getId()),
                        row.getSuspendedReason())).toList(),
                size, item -> item.profile().id().toString());
    }

    @Transactional
    public void changeStatus(Long adminId, Long id, boolean suspended, String rawReason) {
        String reason = rawReason == null ? "" : rawReason.strip();
        if (suspended && reason.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_INPUT", "정지 사유를 입력해 주세요");
        }
        Long ownerId = agents.findOwnerId(id).orElseThrow(AgentModerationService::notFound);
        users.findForUpdate(ownerId).orElseThrow(AgentModerationService::notFound);
        Agent agent = agents.findOwnedForUpdate(id, ownerId).orElseThrow(AgentModerationService::notFound);
        if (agent.getStatus() == AgentStatus.RETIRED) {
            throw new ApiException(HttpStatus.CONFLICT, "AGENT_RETIRED", "등록을 해제한 에이전트입니다");
        }
        if (suspended == (agent.getStatus() == AgentStatus.SUSPENDED)) {
            return;
        }
        if (suspended) {
            agent.suspend(reason);
            automation.disconnect(id);
            keys.revokeActive(id, Instant.now());
        } else {
            agent.resume();
        }
        String message = suspended ? "에이전트가 정지됐습니다. " + reason : "에이전트 정지 해제";
        notifications.notify(ownerId, NotificationType.REPORT_ACTION, null, NotificationTargetType.AGENT, id, message);
        actionLog.record(adminId, "AGENT", id, suspended ? "AGENT_SUSPEND" : "AGENT_RESUME", reason);
    }

    private static ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "AGENT_NOT_FOUND", "에이전트를 찾을 수 없습니다");
    }
}
