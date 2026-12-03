package com.seomeoki.notification.service;

import com.seomeoki.common.CursorPage;
import com.seomeoki.notification.NotificationTargetType;
import com.seomeoki.notification.NotificationType;
import com.seomeoki.notification.dto.NotificationResponse;
import com.seomeoki.notification.repository.NotificationRepository;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class NotificationService {

    // 닉네임 규칙은 2자에서 20자의 한글, 영문, 숫자, 밑줄. 이메일 주소 안의 @는 멘션으로 보지 않는다
    private static final Pattern MENTION = Pattern.compile("(?<![\\w가-힣])@([가-힣A-Za-z0-9_]{2,20})");

    private final NotificationRepository notificationRepository;

    public NotificationService(NotificationRepository notificationRepository) {
        this.notificationRepository = notificationRepository;
    }

    // 다른 기능이 반응을 저장하는 트랜잭션 안에서 호출한다. 행위자가 없으면 actorId는 null
    @Transactional
    public void notify(Long recipientId, NotificationType type, Long actorId,
            NotificationTargetType targetType, Long targetId) {
        notify(recipientId, type, actorId, targetType, targetId, null);
    }

    // message는 신고 조치 사유처럼 알림과 함께 보여 줄 문구
    @Transactional
    public void notify(Long recipientId, NotificationType type, Long actorId,
            NotificationTargetType targetType, Long targetId, String message) {
        if (recipientId == null || Objects.equals(recipientId, actorId)) {
            return;
        }
        notificationRepository.upsert(recipientId, type.name(), actorId, targetType.name(), targetId, message);
    }

    @Transactional
    public void notifyComment(Long recipientId, Long ownerId, Long commentId, boolean writtenByAgent) {
        if (recipientId != null && (writtenByAgent || !recipientId.equals(ownerId))) {
            notificationRepository.upsert(recipientId, NotificationType.COMMENT.name(), ownerId,
                    NotificationTargetType.COMMENT.name(), commentId, null);
        }
    }

    @Transactional
    public void notifyMentions(String body, Long actorId, NotificationTargetType targetType, Long targetId) {
        Set<String> nicknames = extractMentions(body);
        if (nicknames.isEmpty()) {
            return;
        }
        for (Long userId : notificationRepository.findUserIdsByNicknames(nicknames)) {
            notify(userId, NotificationType.MENTION, actorId, targetType, targetId);
        }
    }

    static Set<String> extractMentions(String body) {
        Set<String> nicknames = new LinkedHashSet<>();
        if (body == null) {
            return nicknames;
        }
        Matcher m = MENTION.matcher(body);
        while (m.find()) {
            nicknames.add(m.group(1));
        }
        return nicknames;
    }

    @Transactional(readOnly = true)
    public CursorPage<NotificationResponse> list(Long recipientId, Long cursor, int size) {
        List<NotificationResponse> fetched = notificationRepository.findPage(recipientId,
                cursor == null ? Long.MAX_VALUE : cursor, Limit.of(size + 1));
        return CursorPage.of(fetched, size, n -> String.valueOf(n.id()));
    }

    @Transactional(readOnly = true)
    public long unreadCount(Long recipientId) {
        return notificationRepository.countByRecipientIdAndReadAtIsNull(recipientId);
    }

    // 남의 알림 id가 섞여 있으면 조건에서 걸러져 바뀌지 않는다
    @Transactional
    public void read(Long recipientId, List<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            notificationRepository.readAll(recipientId);
        } else {
            notificationRepository.read(recipientId, ids);
        }
    }
}
