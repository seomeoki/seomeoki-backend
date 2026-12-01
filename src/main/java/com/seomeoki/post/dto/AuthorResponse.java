package com.seomeoki.post.dto;

import com.seomeoki.user.entity.User;

public record AuthorResponse(Long id, String nickname, String profileImageUrl) {

    public static AuthorResponse from(User user) {
        return new AuthorResponse(user.getId(), user.getNickname(), user.getProfileImageUrl());
    }
}
