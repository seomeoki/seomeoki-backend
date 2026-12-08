package com.seomeoki.admin.service;

import com.seomeoki.admin.dto.AdminPostRequest;
import com.seomeoki.admin.dto.HiddenPostResponse;
import com.seomeoki.admin.dto.RestrictedUserResponse;
import com.seomeoki.admin.log.AdminActionLog;
import com.seomeoki.admin.repository.AdminQueryRepository;
import com.seomeoki.common.ApiException;
import com.seomeoki.common.CursorPage;
import com.seomeoki.notification.NotificationTargetType;
import com.seomeoki.notification.NotificationType;
import com.seomeoki.notification.service.NotificationService;
import com.seomeoki.post.service.PostService;
import com.seomeoki.user.service.UserService;
import com.seomeoki.wiki.service.WikiService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AdminService {

    private final PostService postService;
    private final NotificationService notificationService;
    private final UserService userService;
    private final AdminQueryRepository queryRepository;
    private final AdminActionLog actionLog;
    private final WikiService wikiService;

    public AdminService(PostService postService, NotificationService notificationService, UserService userService,
            AdminQueryRepository queryRepository, AdminActionLog actionLog, WikiService wikiService) {
        this.postService = postService;
        this.userService = userService;
        this.notificationService = notificationService;
        this.queryRepository = queryRepository;
        this.actionLog = actionLog;
        this.wikiService = wikiService;
    }

    @Transactional(readOnly = true)
    public CursorPage<HiddenPostResponse> hiddenPosts(Long cursor, int size) {
        return CursorPage.of(queryRepository.hiddenPosts(cursor == null ? Long.MAX_VALUE : cursor, size + 1),
                size, post -> String.valueOf(post.id()));
    }

    @Transactional(readOnly = true)
    public CursorPage<RestrictedUserResponse> restrictedUsers(Long cursor, int size) {
        return CursorPage.of(queryRepository.restrictedUsers(cursor == null ? Long.MAX_VALUE : cursor, size + 1),
                size, user -> String.valueOf(user.id()));
    }

    // 상태를 바꾸면 작성자에게 운영 조치 알림을 보낸다. 고정만 바꾸면 알리지 않는다
    @Transactional
    public void updatePost(Long adminId, Long id, AdminPostRequest req) {
        Long authorId = postService.findAuthorId(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "POST_NOT_FOUND", "글을 찾을 수 없습니다"));
        String reason = req.reason() == null || req.reason().isBlank() ? null : req.reason().trim();
        if (req.status() != null) {
            String action = switch (req.status()) {
                case HIDDEN -> {
                    postService.hide(id, reason);
                    yield "숨김";
                }
                case DELETED -> {
                    postService.delete(id);
                    yield "삭제";
                }
                case PUBLISHED -> {
                    postService.republish(id);
                    yield "다시 게시";
                }
            };
            notificationService.notify(authorId, NotificationType.REPORT_ACTION, null, NotificationTargetType.POST,
                    id, reason == null ? action : action + ". 사유: " + reason);
            actionLog.record(adminId, "POST", id, "POST_" + req.status().name(), reason);
        }
        if (req.pinned() != null) {
            postService.pin(id, req.pinned());
            actionLog.record(adminId, "POST", id, req.pinned() ? "POST_PIN" : "POST_UNPIN", reason);
        }
    }

    // 제한하거나 풀면 대상 회원에게 운영 조치 알림을 보낸다. 운영자는 회원 쪽에서 400으로 막는다
    @Transactional
    public void updateUser(Long adminId, Long id, boolean restricted, String rawReason) {
        String reason = rawReason == null || rawReason.isBlank() ? null : rawReason.trim();
        String action;
        if (restricted) {
            userService.restrict(id, reason);
            action = "계정 제한";
        } else {
            userService.unrestrict(id);
            action = "계정 제한 해제";
        }
        notificationService.notify(id, NotificationType.REPORT_ACTION, null, NotificationTargetType.USER, id,
                reason == null ? action : action + ". 사유: " + reason);
        actionLog.record(adminId, "USER", id, restricted ? "USER_RESTRICT" : "USER_UNRESTRICT", reason);
    }

    @Transactional
    public void updateWiki(Long adminId, String slug, boolean locked) {
        wikiService.setLocked(slug, locked);
        actionLog.record(adminId, "WIKI", wikiService.getDocumentId(slug), locked ? "WIKI_LOCK" : "WIKI_UNLOCK", null);
    }
}
