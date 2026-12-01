package com.seomeoki.notification.dto;

import com.seomeoki.notification.NotificationTargetType;
import com.seomeoki.notification.NotificationType;
import com.seomeoki.user.entity.UserStatus;
import java.time.Instant;

// actor는 행위자가 없는 알림이면 null
public record NotificationResponse(Long id, NotificationType type, Actor actor,
        NotificationTargetType targetType, Long targetId, boolean read, Instant createdAt) {

    // 글 작성자 응답과 같은 모양. 탈퇴한 행위자는 id와 프로필을 비우고 withdrawn만 표시한다
    public record Actor(Long id, String nickname, String profileImageUrl, boolean withdrawn) {
    }

    public NotificationResponse(Long id, NotificationType type, Long actorId, String actorNickname,
            String actorImage, UserStatus actorStatus, NotificationTargetType targetType, Long targetId,
            Instant readAt, Instant createdAt) {
        this(id, type, actor(actorId, actorNickname, actorImage, actorStatus), targetType, targetId,
                readAt != null, createdAt);
    }

    private static Actor actor(Long id, String nickname, String image, UserStatus status) {
        if (id == null) {
            return null;
        }
        if (status == UserStatus.WITHDRAWN) {
            return new Actor(null, null, null, true);
        }
        return new Actor(id, nickname, image, false);
    }
}
