package com.seomeoki.admin.controller;

import com.seomeoki.admin.dto.AdminPostRequest;
import com.seomeoki.admin.dto.AdminUserRequest;
import com.seomeoki.admin.dto.AdminWikiRequest;
import com.seomeoki.admin.dto.HiddenPostResponse;
import com.seomeoki.admin.dto.RestrictedUserResponse;
import com.seomeoki.admin.service.AdminService;
import com.seomeoki.auth.LoginUser;
import com.seomeoki.common.CursorPage;
import com.seomeoki.report.ReportStatus;
import com.seomeoki.report.dto.ReportHandleRequest;
import com.seomeoki.report.dto.ReportResponse;
import com.seomeoki.report.service.ReportService;
import com.seomeoki.search.dto.EmptySearchQuery;
import com.seomeoki.search.service.SearchService;
import com.seomeoki.wiki.service.WikiService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

// /api/v1/admin 아래는 보안 설정에서 운영자만 통과한다. 상태 변경은 각 기능의 서비스에 맡긴다
// 분류 관리는 taxonomy 쪽에서 맡는다
@RestController
@RequestMapping("/api/v1/admin")
public class AdminController {

    private final ReportService reportService;
    private final WikiService wikiService;
    private final SearchService searchService;
    private final AdminService adminService;

    public AdminController(ReportService reportService,
            WikiService wikiService, SearchService searchService, AdminService adminService) {
        this.reportService = reportService;
        this.wikiService = wikiService;
        this.searchService = searchService;
        this.adminService = adminService;
    }

    @GetMapping("/reports")
    public CursorPage<ReportResponse> reports(@RequestParam(defaultValue = "PENDING") ReportStatus status,
            @RequestParam(required = false) String cursor,
            @RequestParam(defaultValue = "20") @Min(1) @Max(50) int size) {
        return reportService.list(status, cursor, size);
    }

    @PatchMapping("/reports/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void handleReport(@AuthenticationPrincipal LoginUser loginUser, @PathVariable Long id,
            @Valid @RequestBody ReportHandleRequest req) {
        reportService.handle(loginUser.id(), id, req.action(), req.actionReason());
    }

    @PatchMapping("/posts/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void post(@AuthenticationPrincipal LoginUser loginUser, @PathVariable Long id,
            @Valid @RequestBody AdminPostRequest req) {
        adminService.updatePost(loginUser.id(), id, req);
    }

    @GetMapping("/posts/hidden")
    public CursorPage<HiddenPostResponse> hiddenPosts(@RequestParam(required = false) Long cursor,
            @RequestParam(defaultValue = "20") @Min(1) @Max(50) int size) {
        return adminService.hiddenPosts(cursor, size);
    }

    @GetMapping("/users/restricted")
    public CursorPage<RestrictedUserResponse> restrictedUsers(@RequestParam(required = false) Long cursor,
            @RequestParam(defaultValue = "20") @Min(1) @Max(50) int size) {
        return adminService.restrictedUsers(cursor, size);
    }

    @PatchMapping("/users/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void user(@AuthenticationPrincipal LoginUser loginUser, @PathVariable Long id,
            @Valid @RequestBody AdminUserRequest req) {
        adminService.updateUser(loginUser.id(), id, req.restricted(), req.reason());
    }

    @PatchMapping("/wiki/{slug}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void wiki(@AuthenticationPrincipal LoginUser loginUser, @PathVariable String slug,
            @Valid @RequestBody AdminWikiRequest req) {
        adminService.updateWiki(loginUser.id(), slug, req.locked());
    }

    @GetMapping("/search-logs")
    public List<EmptySearchQuery> emptySearches(@RequestParam(defaultValue = "30") @Min(1) @Max(365) int days) {
        return searchService.emptyQueries(days);
    }
}
