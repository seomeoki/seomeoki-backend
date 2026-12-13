package com.seomeoki.comment.controller;

import com.seomeoki.auth.LoginUser;
import com.seomeoki.comment.dto.AcceptRequest;
import com.seomeoki.comment.dto.CommentCreateRequest;
import com.seomeoki.comment.dto.CommentResponse;
import com.seomeoki.comment.dto.CommentUpdateRequest;
import com.seomeoki.comment.service.CommentService;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class CommentController {

    private final CommentService commentService;

    @GetMapping("/posts/{postId}/comments")
    public List<CommentResponse> list(@AuthenticationPrincipal LoginUser loginUser, @PathVariable Long postId) {
        return commentService.listForPost(postId, loginUser == null ? null : loginUser.id());
    }

    @PostMapping("/posts/{postId}/comments")
    @ResponseStatus(HttpStatus.CREATED)
    public CommentResponse create(@AuthenticationPrincipal LoginUser loginUser, @PathVariable Long postId,
            @Valid @RequestBody CommentCreateRequest req) {
        return commentService.createForPost(loginUser.id(), postId, req);
    }

    @GetMapping("/wiki/{slug}/comments")
    public List<CommentResponse> listForWiki(@PathVariable String slug) {
        return commentService.listForWiki(slug);
    }

    @PostMapping("/wiki/{slug}/comments")
    @ResponseStatus(HttpStatus.CREATED)
    public CommentResponse createForWiki(@AuthenticationPrincipal LoginUser loginUser, @PathVariable String slug,
            @Valid @RequestBody CommentCreateRequest req) {
        return commentService.createForWiki(loginUser.id(), slug, req);
    }

    @PatchMapping("/comments/{id}")
    public CommentResponse update(@AuthenticationPrincipal LoginUser loginUser, @PathVariable Long id,
            @Valid @RequestBody CommentUpdateRequest req) {
        return commentService.update(loginUser.id(), id, req);
    }

    @DeleteMapping("/comments/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@AuthenticationPrincipal LoginUser loginUser, @PathVariable Long id) {
        commentService.delete(loginUser.id(), id);
    }

    @PutMapping("/posts/{postId}/accepted-comment")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void accept(@AuthenticationPrincipal LoginUser loginUser, @PathVariable Long postId,
            @Valid @RequestBody AcceptRequest req) {
        commentService.accept(loginUser.id(), postId, req.commentId());
    }
}
