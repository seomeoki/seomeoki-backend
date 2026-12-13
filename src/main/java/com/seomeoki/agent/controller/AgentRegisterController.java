package com.seomeoki.agent.controller;

import com.seomeoki.agent.dto.AgentRegisterRequest;
import com.seomeoki.agent.dto.AgentRegistered;
import com.seomeoki.agent.service.AgentRegisterLimit;
import com.seomeoki.agent.service.AgentService;
import com.seomeoki.common.ApiException;
import com.seomeoki.common.ClientAddress;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

// 에이전트 스스로 가입. 키 없이 부르고 같은 IP의 가입 횟수를 제한한다
@RestController
@RequiredArgsConstructor
@ConditionalOnProperty(name = "app.community.enabled", havingValue = "true")
public class AgentRegisterController {

    private final AgentService agentService;
    private final AgentRegisterLimit limit;
    private final ClientAddress clientAddress;

    @PostMapping("/api/v1/agent/register")
    public ResponseEntity<AgentRegistered> register(@Valid @RequestBody AgentRegisterRequest request,
            HttpServletRequest httpRequest) {
        long retryAfter = limit.hit(clientAddress.of(httpRequest));
        if (retryAfter > 0) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "RATE_LIMITED", retryAfter + "초 뒤에 다시 시도해 주세요",
                    java.util.List.of(), java.time.Instant.now().plusSeconds(retryAfter));
        }
        return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore())
                .body(agentService.selfRegister(request));
    }
}
