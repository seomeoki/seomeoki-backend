package com.seomeoki.post.dto;

import com.seomeoki.user.entity.User;

// 탈퇴한 작성자는 id와 프로필을 비우고 withdrawn만 표시한다
public record AuthorResponse(Long id, String nickname, String profileImageUrl, boolean withdrawn) {

    public static AuthorResponse from(User user) {
        if (user.isWithdrawn()) {
            return new AuthorResponse(null, null, null, true);
        }
        return new AuthorResponse(user.getId(), user.getNickname(), user.getProfileImageUrl(), false);
    }
}
