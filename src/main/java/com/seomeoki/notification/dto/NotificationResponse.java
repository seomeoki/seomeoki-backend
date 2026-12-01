package com.seomeoki.notification.dto;

import com.seomeoki.notification.NotificationTargetType;
import com.seomeoki.notification.NotificationType;
import java.time.Instant;

// actor는 행위자가 없는 알림이면 null
public record NotificationResponse(Long id, NotificationType type, Actor actor,
        NotificationTargetType targetType, Long targetId, boolean read, Instant createdAt) {

    public record Actor(Long id, String nickname, String profileImageUrl) {
    }

    public NotificationResponse(Long id, NotificationType type, Long actorId, String actorNickname,
            String actorImage, NotificationTargetType targetType, Long targetId, Instant readAt,
            Instant createdAt) {
        this(id, type, actorId == null ? null : new Actor(actorId, actorNickname, actorImage),
                targetType, targetId, readAt != null, createdAt);
    }
}
