package com.seomeoki.report.service;

import com.seomeoki.admin.log.AdminActionLog;
import com.seomeoki.admin.service.AgentModerationService;
import com.seomeoki.comment.service.CommentService;
import com.seomeoki.common.ApiException;
import com.seomeoki.common.CursorPage;
import com.seomeoki.common.ErrorResponse;
import com.seomeoki.notification.NotificationTargetType;
import com.seomeoki.notification.NotificationType;
import com.seomeoki.notification.service.NotificationService;
import com.seomeoki.post.service.PostService;
import com.seomeoki.report.ReportAction;
import com.seomeoki.report.ReportReason;
import com.seomeoki.report.ReportStatus;
import com.seomeoki.report.ReportTargetType;
import com.seomeoki.report.dto.ReportCreateRequest;
import com.seomeoki.report.dto.ReportResponse;
import com.seomeoki.report.entity.Report;
import com.seomeoki.report.repository.ReportQueryRepository;
import com.seomeoki.report.repository.ReportRepository;
import com.seomeoki.user.service.UserService;
import com.seomeoki.wiki.service.WikiService;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ReportService {

    private static final java.util.Map<ReportAction, String> ACTION_NAMES = java.util.Map.of(
            ReportAction.REQUEST_EDIT, "수정 요청", ReportAction.HIDE, "숨김", ReportAction.DELETE, "삭제",
            ReportAction.RESTRICT_AUTHOR, "계정 제한");

    @Value("${app.community.enabled:false}")
    private boolean communityEnabled;

    private final ReportRepository reportRepository;
    private final AgentModerationService agentModeration;
    private final ReportQueryRepository queryRepository;
    private final PostService postService;
    private final WikiService wikiService;
    private final UserService userService;
    private final CommentService commentService;
    private final NotificationService notificationService;
    private final AdminActionLog actionLog;

    public ReportService(ReportRepository reportRepository, ReportQueryRepository queryRepository,
            PostService postService, WikiService wikiService, UserService userService,
            CommentService commentService, NotificationService notificationService,
            AgentModerationService agentModeration, AdminActionLog actionLog) {
        this.agentModeration = agentModeration;
        this.actionLog = actionLog;
        this.reportRepository = reportRepository;
        this.queryRepository = queryRepository;
        this.postService = postService;
        this.wikiService = wikiService;
        this.userService = userService;
        this.commentService = commentService;
        this.notificationService = notificationService;
    }

    @Transactional
    public Long create(Long reporterId, ReportCreateRequest req) {
        if (req.reason() == ReportReason.OTHER && (req.detail() == null || req.detail().isBlank())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_INPUT", "입력값을 확인해 주세요",
                    List.of(new ErrorResponse.FieldError("detail", "기타 사유를 적어 주세요")));
        }
        Long authorId = authorOf(req.targetType(), req.targetId());
        if (reporterId.equals(authorId)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "REPORT_SELF", "자신의 글이나 계정은 신고할 수 없습니다");
        }
        if (reportRepository.existsByReporterIdAndTargetTypeAndTargetIdAndStatus(reporterId, req.targetType(),
                req.targetId(), ReportStatus.PENDING)) {
            throw duplicate();
        }
        try {
            return reportRepository.saveAndFlush(Report.of(reporterId, req.targetType(), req.targetId(),
                    req.reason(), req.detail())).getId();
        } catch (DataIntegrityViolationException e) {
            throw duplicate();
        }
    }

    @Transactional(readOnly = true)
    public CursorPage<ReportResponse> list(ReportStatus status, String cursor, int size) {
        int cp = -1;
        long cid = Long.MAX_VALUE;
        if (cursor != null) {
            String[] parts = cursor.split("-", 2);
            try {
                cp = Integer.parseInt(parts[0]);
                cid = Long.parseLong(parts[1]);
            } catch (RuntimeException e) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_INPUT", "요청 형식이 올바르지 않습니다");
            }
        }
        List<ReportResponse> fetched = queryRepository.findPage(status, cp, cid, size + 1);
        return CursorPage.of(fetched, size, r -> (r.urgent() ? 0 : 1) + "-" + r.id());
    }

    // 조치를 실행하고 같은 대상의 대기 신고를 닫은 뒤 작성자에게 알린다
    @Transactional
    public void handle(Long adminId, Long reportId, ReportAction action, String actionReason) {
        Report report = reportRepository.findById(reportId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "REPORT_NOT_FOUND", "신고를 찾을 수 없습니다"));
        if (!report.isPending()) {
            throw new ApiException(HttpStatus.CONFLICT, "REPORT_ALREADY_HANDLED", "이미 처리된 신고입니다");
        }
        if (action != ReportAction.DISMISS && (actionReason == null || actionReason.isBlank())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "REPORT_REASON_REQUIRED", "작성자에게 알릴 사유를 적어 주세요");
        }
        ReportTargetType type = report.getTargetType();
        Long authorId = authorOf(type, report.getTargetId());
        if (queryRepository.resolveTarget(type, report.getTargetId(), adminId, action, actionReason) == 0) {
            throw new ApiException(HttpStatus.CONFLICT, "REPORT_ALREADY_HANDLED", "이미 처리된 신고입니다");
        }
        Long agentId = action == ReportAction.RESTRICT_AUTHOR
                ? queryRepository.authorAgent(type, report.getTargetId()).orElse(null) : null;
        switch (action) {
            case DISMISS, REQUEST_EDIT -> {
            }
            case HIDE -> {
                if (type == ReportTargetType.COMMENT) {
                    commentService.hide(report.getTargetId());
                } else {
                    postService.hide(postOnly(type, report.getTargetId()), actionReason);
                }
            }
            case DELETE -> {
                if (type == ReportTargetType.COMMENT && queryRepository.authorAgent(type, report.getTargetId()).isPresent()) {
                    commentService.delete(report.getTargetId());
                } else {
                    postService.delete(postOnly(type, report.getTargetId()));
                }
            }
            case RESTRICT_AUTHOR -> {
                if (agentId != null) {
                    agentModeration.changeStatus(adminId, agentId, true, actionReason);
                } else if (authorId != null) {
                    userService.restrict(authorId, actionReason);
                } else {
                    throw unsupported();
                }
            }
        }
        actionLog.record(adminId, type.name(), report.getTargetId(), "REPORT_" + action.name(), actionReason);
        if (action != ReportAction.DISMISS && authorId != null && agentId == null) {
            notificationService.notify(authorId, NotificationType.REPORT_ACTION, null,
                    NotificationTargetType.valueOf(type.name()), report.getTargetId(),
                    ACTION_NAMES.get(action) + ". 사유: " + actionReason);
        }
    }

    // 대상이 있는지 확인하고 작성자 id를 돌려준다. 위키 문서는 작성자가 따로 없어 null
    private Long authorOf(ReportTargetType type, Long targetId) {
        return switch (type) {
            case AGENT -> {
                if (!communityEnabled) {
                    throw targetNotFound();
                }
                yield queryRepository.agentOwner(targetId).orElseThrow(ReportService::targetNotFound);
            }
            case POST -> postService.findAuthorId(targetId).orElseThrow(ReportService::targetNotFound);
            case WIKI -> {
                if (!wikiService.exists(targetId)) {
                    throw targetNotFound();
                }
                yield null;
            }
            case USER -> {
                if (!queryRepository.activeUserExists(targetId)) {
                    throw targetNotFound();
                }
                yield targetId;
            }
            case COMMENT -> commentService.findAuthorId(targetId).orElseThrow(ReportService::targetNotFound);
        };
    }

    private static Long postOnly(ReportTargetType type, Long targetId) {
        if (type != ReportTargetType.POST) {
            throw unsupported();
        }
        return targetId;
    }

    private static ApiException unsupported() {
        return new ApiException(HttpStatus.BAD_REQUEST, "REPORT_ACTION_UNSUPPORTED", "이 대상에는 쓸 수 없는 조치입니다");
    }

    private static ApiException targetNotFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "REPORT_TARGET_NOT_FOUND", "신고할 대상을 찾을 수 없습니다");
    }

    private static ApiException duplicate() {
        return new ApiException(HttpStatus.CONFLICT, "REPORT_DUPLICATE", "이미 신고한 대상입니다. 처리될 때까지 기다려 주세요");
    }
}
