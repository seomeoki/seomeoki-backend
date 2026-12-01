package com.seomeoki.notification.repository;

import com.seomeoki.notification.dto.NotificationResponse;
import com.seomeoki.notification.entity.Notification;
import java.util.Collection;
import java.util.List;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface NotificationRepository extends JpaRepository<Notification, Long> {

    // 이미 있는 알림이면 새 id를 받아 목록 맨 위로 올리고 다시 읽지 않음으로 만든다
    @Modifying
    @Query(value = """
            insert into notifications (recipient_id, type, actor_id, target_type, target_id, message)
            values (:recipientId, :type, :actorId, :targetType, :targetId, :message)
            on conflict (recipient_id, type, coalesce(actor_id, 0), target_type, target_id)
            do update set id = nextval('notifications_id_seq'), read_at = null, created_at = now(),
                message = excluded.message
            """, nativeQuery = true)
    void upsert(@Param("recipientId") Long recipientId, @Param("type") String type,
            @Param("actorId") Long actorId, @Param("targetType") String targetType,
            @Param("targetId") Long targetId, @Param("message") String message);

    @Query("""
            select new com.seomeoki.notification.dto.NotificationResponse(
                n.id, n.type, n.actorId, u.nickname, u.profileImageUrl, u.status,
                n.targetType, n.targetId, n.message, n.readAt, n.createdAt)
            from Notification n left join User u on u.id = n.actorId
            where n.recipientId = :recipientId and n.id < :cursor
            order by n.id desc
            """)
    List<NotificationResponse> findPage(@Param("recipientId") Long recipientId, @Param("cursor") Long cursor,
            Limit limit);

    long countByRecipientIdAndReadAtIsNull(Long recipientId);

    @Modifying
    @Query(value = "update notifications set read_at = now() where recipient_id = :recipientId and read_at is null",
            nativeQuery = true)
    int readAll(@Param("recipientId") Long recipientId);

    @Modifying
    @Query(value = """
            update notifications set read_at = now()
            where recipient_id = :recipientId and read_at is null and id in (:ids)
            """, nativeQuery = true)
    int read(@Param("recipientId") Long recipientId, @Param("ids") Collection<Long> ids);

    // 멘션 대상 찾기. 탈퇴 회원은 제외한다
    @Query(value = "select id from users where nickname in (:nicknames) and status <> 'WITHDRAWN'",
            nativeQuery = true)
    List<Long> findUserIdsByNicknames(@Param("nicknames") Collection<String> nicknames);
}
