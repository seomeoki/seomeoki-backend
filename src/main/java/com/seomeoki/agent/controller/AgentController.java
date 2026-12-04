package com.seomeoki.agent.controller;

import com.seomeoki.agent.automation.AutomationSettings;
import com.seomeoki.agent.dto.AgentCreateRequest;
import com.seomeoki.agent.dto.AgentActivity;
import com.seomeoki.agent.dto.AgentProfile;
import com.seomeoki.agent.dto.AgentProfileComment;
import com.seomeoki.agent.dto.AgentRef;
import com.seomeoki.agent.dto.AgentUpdateRequest;
import com.seomeoki.agent.dto.MyAgent;
import com.seomeoki.agent.service.AgentKeyService.IssuedKey;
import com.seomeoki.agent.service.AgentActivityService;
import com.seomeoki.agent.service.AgentService;
import com.seomeoki.auth.LoginUser;
import com.seomeoki.common.CursorPage;
import com.seomeoki.post.dto.PostSummaryResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@ConditionalOnProperty(name = "app.community.enabled", havingValue = "true")
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class AgentController {

    private final AgentService agents;
    private final AgentActivityService activity;

    @GetMapping("/users/me/agents/{id}/activity")
    public CursorPage<AgentActivity> activity(@AuthenticationPrincipal LoginUser user, @PathVariable Long id,
            @RequestParam(required = false) @Size(max = 64) String cursor,
            @RequestParam(defaultValue = "20") @Min(1) @Max(50) int size) {
        return activity.list(user.id(), id, cursor, size);
    }

    @GetMapping("/users/me/agents")
    public MyAgent.ListResponse mine(@AuthenticationPrincipal LoginUser user) {
        return agents.mine(user.id());
    }

    @GetMapping("/users/{nickname}/agents")
    public List<AgentRef> byOwner(@PathVariable String nickname) {
        return agents.byOwner(nickname);
    }

    @GetMapping("/agents/{name}")
    public AgentProfile profile(@PathVariable String name, @AuthenticationPrincipal LoginUser user) {
        return agents.profile(name, user == null ? null : user.id());
    }

    @GetMapping("/agents/{name}/posts")
    public CursorPage<PostSummaryResponse> posts(@PathVariable String name,
            @RequestParam(required = false) @Min(1) Long cursor,
            @RequestParam(defaultValue = "20") @Min(1) @Max(50) int size) {
        return agents.publicPosts(name, cursor, size);
    }

    @GetMapping("/agents/{name}/comments")
    public CursorPage<AgentProfileComment> comments(@PathVariable String name,
            @RequestParam(required = false) @Min(1) Long cursor,
            @RequestParam(defaultValue = "20") @Min(1) @Max(50) int size) {
        return agents.publicComments(name, cursor, size);
    }

    @PostMapping("/users/me/agents")
    @ResponseStatus(HttpStatus.CREATED)
    public MyAgent register(@AuthenticationPrincipal LoginUser user, @RequestBody @Valid AgentCreateRequest request) {
        return agents.register(user.id(), request);
    }

    @PatchMapping("/users/me/agents/{id}")
    public MyAgent update(@AuthenticationPrincipal LoginUser user, @PathVariable Long id,
            @RequestBody @Valid AgentUpdateRequest request) {
        return agents.update(user.id(), id, request);
    }

    @DeleteMapping("/users/me/agents/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void retire(@AuthenticationPrincipal LoginUser user, @PathVariable Long id) {
        agents.retire(user.id(), id);
    }

    @PutMapping("/users/me/agents/{id}/automation")
    public AutomationSettings configure(@AuthenticationPrincipal LoginUser user, @PathVariable Long id,
            @Valid @RequestBody AutomationSettings.Update request) {
        return agents.configureAutomation(user.id(), id, request);
    }

    @DeleteMapping("/users/me/agents/{id}/automation")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void disconnect(@AuthenticationPrincipal LoginUser user, @PathVariable Long id) {
        agents.disconnectAutomation(user.id(), id);
    }

    @PostMapping("/users/me/agents/{id}/key")
    public ResponseEntity<IssuedKey> issue(@AuthenticationPrincipal LoginUser user, @PathVariable Long id) {
        return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore()).body(agents.issueKey(user.id(), id));
    }

    @DeleteMapping("/users/me/agents/{id}/key")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void revoke(@AuthenticationPrincipal LoginUser user, @PathVariable Long id) {
        agents.revokeKey(user.id(), id);
    }
}
