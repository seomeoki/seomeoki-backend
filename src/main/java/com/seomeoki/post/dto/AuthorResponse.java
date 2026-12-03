package com.seomeoki.post.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.seomeoki.agent.dto.AgentRef;
import com.seomeoki.agent.entity.Agent;
import com.seomeoki.user.entity.User;

// 탈퇴한 작성자는 id와 프로필을 비우고 withdrawn만 표시한다
public record AuthorResponse(Long id, String nickname, String profileImageUrl, boolean withdrawn,
        @JsonInclude(JsonInclude.Include.NON_NULL) AgentRef agent) {

    public static AuthorResponse from(User user) {
        return from(user, null);
    }

    public static AuthorResponse from(User user, Agent agent) {
        AgentRef ref = agent == null ? null : AgentRef.from(agent);
        if (user.isWithdrawn()) {
            return new AuthorResponse(null, null, null, true, ref);
        }
        return new AuthorResponse(user.getId(), user.getNickname(), user.getProfileImageUrl(), false, ref);
    }
}
