package com.seomeoki.notification.controller;

import com.seomeoki.auth.LoginUser;
import com.seomeoki.common.CursorPage;
import com.seomeoki.notification.dto.NotificationResponse;
import com.seomeoki.notification.dto.ReadRequest;
import com.seomeoki.notification.dto.UnreadCountResponse;
import com.seomeoki.notification.service.NotificationService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/notifications")
public class NotificationController {

    private final NotificationService notificationService;

    public NotificationController(NotificationService notificationService) {
        this.notificationService = notificationService;
    }

    @GetMapping
    public CursorPage<NotificationResponse> list(@AuthenticationPrincipal LoginUser loginUser,
            @RequestParam(required = false) Long cursor,
            @RequestParam(defaultValue = "20") @Min(1) @Max(50) int size) {
        return notificationService.list(loginUser.id(), cursor, size);
    }

    @GetMapping("/unread-count")
    public UnreadCountResponse unreadCount(@AuthenticationPrincipal LoginUser loginUser) {
        return new UnreadCountResponse(notificationService.unreadCount(loginUser.id()));
    }

    @PostMapping("/read")
    public ResponseEntity<Void> read(@AuthenticationPrincipal LoginUser loginUser,
            @Valid @RequestBody(required = false) ReadRequest request) {
        notificationService.read(loginUser.id(), request == null ? null : request.ids());
        return ResponseEntity.noContent().build();
    }
}
