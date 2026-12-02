package com.seomeoki.tried.controller;

import com.seomeoki.auth.LoginUser;
import com.seomeoki.common.CursorPage;
import com.seomeoki.tried.dto.TriedRequest;
import com.seomeoki.tried.dto.TriedResponse;
import com.seomeoki.tried.service.TriedService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/posts/{postId}/tried")
@RequiredArgsConstructor
public class TriedController {

    private final TriedService triedService;

    @GetMapping
    public CursorPage<TriedResponse> list(@PathVariable Long postId,
            @RequestParam(required = false) Long cursor,
            @RequestParam(defaultValue = "20") @Min(1) @Max(50) int size) {
        return triedService.list(postId, cursor, size);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public TriedResponse create(@AuthenticationPrincipal LoginUser loginUser, @PathVariable Long postId,
            @Valid @RequestBody TriedRequest req) {
        return triedService.create(loginUser.id(), postId, req);
    }
}
