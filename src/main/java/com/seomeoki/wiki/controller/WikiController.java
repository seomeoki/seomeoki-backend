package com.seomeoki.wiki.controller;

import com.seomeoki.auth.LoginUser;
import com.seomeoki.common.CursorPage;
import com.seomeoki.post.dto.PostSummaryResponse;
import com.seomeoki.wiki.WikiKind;
import com.seomeoki.wiki.dto.RevisionResponse;
import com.seomeoki.wiki.dto.WikiConflictResponse;
import com.seomeoki.wiki.dto.WikiCreateRequest;
import com.seomeoki.wiki.dto.WikiDocumentResponse;
import com.seomeoki.wiki.dto.WikiEditRequest;
import com.seomeoki.wiki.dto.WikiRevertRequest;
import com.seomeoki.wiki.dto.WikiSlugConflictResponse;
import com.seomeoki.wiki.dto.WikiSummaryResponse;
import com.seomeoki.wiki.service.WikiConflictException;
import com.seomeoki.wiki.service.WikiService;
import com.seomeoki.wiki.service.WikiSlugTakenException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/wiki")
public class WikiController {

    private final WikiService wikiService;

    public WikiController(WikiService wikiService) {
        this.wikiService = wikiService;
    }

    @GetMapping
    public CursorPage<WikiSummaryResponse> list(@RequestParam(required = false) WikiKind kind,
            @RequestParam(required = false) Long cursor,
            @RequestParam(defaultValue = "20") @Min(1) @Max(50) int size) {
        return wikiService.list(kind, cursor, size);
    }

    @GetMapping("/recent")
    public CursorPage<RevisionResponse> recent(@RequestParam(required = false) Long cursor,
            @RequestParam(defaultValue = "20") @Min(1) @Max(50) int size) {
        return wikiService.recent(cursor, size);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public WikiDocumentResponse create(@AuthenticationPrincipal LoginUser loginUser,
            @Valid @RequestBody WikiCreateRequest req) {
        return wikiService.create(loginUser.id(), req);
    }

    @GetMapping("/{slug}")
    public WikiDocumentResponse get(@PathVariable String slug) {
        return wikiService.get(slug);
    }

    @PutMapping("/{slug}")
    public WikiDocumentResponse edit(@AuthenticationPrincipal LoginUser loginUser, HttpServletRequest request,
            @PathVariable String slug, @Valid @RequestBody WikiEditRequest req) {
        return wikiService.edit(loginUser.id(), isAdmin(request), slug, req);
    }

    @GetMapping("/{slug}/revisions")
    public CursorPage<RevisionResponse> revisions(@PathVariable String slug,
            @RequestParam(required = false) Integer cursor,
            @RequestParam(defaultValue = "20") @Min(1) @Max(50) int size) {
        return wikiService.revisions(slug, cursor, size);
    }

    @GetMapping("/{slug}/related-posts")
    public List<PostSummaryResponse> relatedPosts(@PathVariable String slug) {
        return wikiService.relatedPosts(slug);
    }

    @GetMapping("/{slug}/revisions/{no}")
    public RevisionResponse revision(@PathVariable String slug, @PathVariable int no) {
        return wikiService.revision(slug, no);
    }

    @PostMapping("/{slug}/revert")
    public WikiDocumentResponse revert(@AuthenticationPrincipal LoginUser loginUser, HttpServletRequest request,
            @PathVariable String slug, @Valid @RequestBody WikiRevertRequest req) {
        return wikiService.revert(loginUser.id(), isAdmin(request), slug, req);
    }

    @PutMapping("/{slug}/sources/{postId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void addSource(HttpServletRequest request, @PathVariable String slug, @PathVariable Long postId) {
        wikiService.addSource(isAdmin(request), slug, postId);
    }

    @DeleteMapping("/{slug}/sources/{postId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removeSource(HttpServletRequest request, @PathVariable String slug, @PathVariable Long postId) {
        wikiService.removeSource(isAdmin(request), slug, postId);
    }

    @ExceptionHandler(WikiConflictException.class)
    public ResponseEntity<WikiConflictResponse> conflict(WikiConflictException e) {
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(new WikiConflictResponse("WIKI_CONFLICT", e.getMessage(), List.of(), e.getCurrent()));
    }

    @ExceptionHandler(WikiSlugTakenException.class)
    public ResponseEntity<WikiSlugConflictResponse> slugConflict(WikiSlugTakenException e) {
        return ResponseEntity.status(e.getStatus())
                .body(new WikiSlugConflictResponse(e.getCode(), e.getMessage(), e.getFieldErrors(), e.getSlug()));
    }

    // 역할은 요청마다 DB 기준으로 정해진다
    private static boolean isAdmin(HttpServletRequest request) {
        return request.isUserInRole("ADMIN");
    }
}
