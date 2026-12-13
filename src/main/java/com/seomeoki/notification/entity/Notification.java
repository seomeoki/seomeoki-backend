package com.seomeoki.notification.entity;

import com.seomeoki.notification.NotificationTargetType;
import com.seomeoki.notification.NotificationType;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

// 조회용 엔티티. 생성은 중복 처리를 위해 NotificationRepository.upsert로 한다
@Entity
@Table(name = "notifications")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Notification {

    @Id
    private Long id;

    private Long recipientId;

    @Enumerated(EnumType.STRING)
    private NotificationType type;

    private Long actorId;

    private Long agentId;

    @Enumerated(EnumType.STRING)
    private NotificationTargetType targetType;

    private Long targetId;

    private String message;

    private Instant readAt;

    private Instant createdAt;
}
