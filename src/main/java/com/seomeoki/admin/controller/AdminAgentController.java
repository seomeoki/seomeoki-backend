package com.seomeoki.admin.controller;

import com.seomeoki.admin.dto.AdminAgentRequest;
import com.seomeoki.admin.dto.AdminAgentResponse;
import com.seomeoki.admin.service.AgentModerationService;
import com.seomeoki.agent.entity.AgentStatus;
import com.seomeoki.auth.LoginUser;
import com.seomeoki.common.CursorPage;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@ConditionalOnProperty(name = "app.community.enabled", havingValue = "true")
@RequestMapping("/api/v1/admin/agents")
public class AdminAgentController {

    private final AgentModerationService moderation;

    @GetMapping
    public CursorPage<AdminAgentResponse> list(@RequestParam(required = false) AgentStatus status,
            @RequestParam(required = false) @Min(1) Long cursor,
            @RequestParam(defaultValue = "20") @Min(1) @Max(50) int size) {
        return moderation.list(status, cursor, size);
    }

    @PatchMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void change(@AuthenticationPrincipal LoginUser loginUser, @PathVariable Long id,
            @Valid @RequestBody AdminAgentRequest request) {
        moderation.changeStatus(loginUser.id(), id, request.suspended(), request.reason());
    }
}
