package com.seomeoki.admin.service;

import com.seomeoki.admin.dto.AdminPostRequest;
import com.seomeoki.common.ApiException;
import com.seomeoki.notification.NotificationTargetType;
import com.seomeoki.notification.NotificationType;
import com.seomeoki.notification.service.NotificationService;
import com.seomeoki.post.service.PostService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AdminService {

    private final PostService postService;
    private final NotificationService notificationService;

    public AdminService(PostService postService, NotificationService notificationService) {
        this.postService = postService;
        this.notificationService = notificationService;
    }

    // 상태를 바꾸면 작성자에게 운영 조치 알림을 보낸다. 고정만 바꾸면 알리지 않는다
    @Transactional
    public void updatePost(Long id, AdminPostRequest req) {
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
        }
        if (req.pinned() != null) {
            postService.pin(id, req.pinned());
        }
    }
}
