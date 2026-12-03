package com.seomeoki.post.controller;

import com.seomeoki.auth.LoginUser;
import com.seomeoki.common.CursorPage;
import com.seomeoki.post.dto.CommunityPostRequest;
import com.seomeoki.post.dto.PostDetailResponse;
import com.seomeoki.post.dto.PostSummaryResponse;
import com.seomeoki.post.entity.CommunityBoard;
import com.seomeoki.post.service.PostService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@ConditionalOnProperty(name = "app.community.enabled", havingValue = "true")
@RequestMapping("/api/v1/community/posts")
@RequiredArgsConstructor
public class CommunityController {

    private final PostService postService;

    @GetMapping
    public CursorPage<PostSummaryResponse> list(@RequestParam(required = false) CommunityBoard board,
            @RequestParam(required = false) @Min(1) Long cursor,
            @RequestParam(defaultValue = "20") @Min(1) @Max(50) int size) {
        return postService.listCommunity(board, cursor, size);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public PostDetailResponse create(@AuthenticationPrincipal LoginUser member,
            @Valid @RequestBody CommunityPostRequest request) {
        return postService.createCommunity(member.id(), request);
    }
}
