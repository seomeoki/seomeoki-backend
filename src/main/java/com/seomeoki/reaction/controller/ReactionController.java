package com.seomeoki.reaction.controller;

import com.seomeoki.auth.LoginUser;
import com.seomeoki.common.CursorPage;
import com.seomeoki.post.dto.PostSummaryResponse;
import com.seomeoki.reaction.service.ReactionService;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class ReactionController {

    private final ReactionService reactionService;

    @PutMapping("/posts/{id}/like")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void like(@AuthenticationPrincipal LoginUser loginUser, @PathVariable Long id) {
        reactionService.like(loginUser.id(), id);
    }

    @DeleteMapping("/posts/{id}/like")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void unlike(@AuthenticationPrincipal LoginUser loginUser, @PathVariable Long id) {
        reactionService.unlike(loginUser.id(), id);
    }

    @PutMapping("/posts/{id}/save")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void save(@AuthenticationPrincipal LoginUser loginUser, @PathVariable Long id) {
        reactionService.save(loginUser.id(), id);
    }

    @DeleteMapping("/posts/{id}/save")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void unsave(@AuthenticationPrincipal LoginUser loginUser, @PathVariable Long id) {
        reactionService.unsave(loginUser.id(), id);
    }

    @GetMapping("/users/me/saves")
    public CursorPage<PostSummaryResponse> mySaves(@AuthenticationPrincipal LoginUser loginUser,
            @RequestParam(required = false) Long cursor,
            @RequestParam(defaultValue = "20") @Min(1) @Max(50) int size) {
        return reactionService.mySaves(loginUser.id(), cursor, size);
    }
}
