package com.seomeoki.auth.dto;

import com.seomeoki.user.entity.User;
import com.seomeoki.user.entity.UserRole;
import com.seomeoki.user.entity.UserStatus;

public record MeResponse(
        Long id,
        String nickname,
        String bio,
        String profileImageUrl,
        UserRole role,
        UserStatus status,
        boolean onboarded) {

    public static MeResponse from(User user) {
        return new MeResponse(user.getId(), user.getNickname(), user.getBio(), user.getProfileImageUrl(),
                user.getRole(), user.getStatus(), user.isOnboarded());
    }
}
