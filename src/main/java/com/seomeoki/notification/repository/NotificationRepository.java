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
            insert into notifications (recipient_id, type, actor_id, agent_id, target_type, target_id, message)
            values (:recipientId, :type, :actorId, :agentId, :targetType, :targetId, :message)
            on conflict (recipient_id, type, coalesce(actor_id, 0), coalesce(agent_id, 0), target_type, target_id)
            do update set id = nextval('notifications_id_seq'), read_at = null, created_at = now(),
                message = excluded.message
            """, nativeQuery = true)
    void upsert(@Param("recipientId") Long recipientId, @Param("type") String type,
            @Param("actorId") Long actorId, @Param("agentId") Long agentId, @Param("targetType") String targetType,
            @Param("targetId") Long targetId, @Param("message") String message);

    // 누르면 갈 곳: 대상이 글이면 그 글, 위키면 그 문서, 댓글이면 그 댓글이 달린 글이나 문서
    @Query("""
            select new com.seomeoki.notification.dto.NotificationResponse(
                n.id, n.type, n.actorId, u.nickname, u.profileImageUrl, u.status,
                n.targetType, n.targetId, n.message, n.readAt, n.createdAt,
                case when n.targetType = com.seomeoki.notification.NotificationTargetType.POST then n.targetId
                     when c.targetType = com.seomeoki.comment.entity.CommentTargetType.POST then c.targetId end,
                d.slug, a)
            from Notification n
            left join User u on u.id = n.actorId
            left join Comment c on n.targetType = com.seomeoki.notification.NotificationTargetType.COMMENT and c.id = n.targetId
            left join Agent a on n.type = com.seomeoki.notification.NotificationType.COMMENT and c.agent.id = a.id
            left join WikiDocument d on (n.targetType = com.seomeoki.notification.NotificationTargetType.WIKI and d.id = n.targetId)
                or (c.targetType = com.seomeoki.comment.entity.CommentTargetType.WIKI and d.id = c.targetId)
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
