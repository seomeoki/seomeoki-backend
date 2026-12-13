package com.seomeoki.reaction.controller;

import com.seomeoki.auth.LoginUser;
import com.seomeoki.reaction.service.UpvoteService;
import com.seomeoki.reaction.service.UpvoteService.Voter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class UpvoteController {

    private final UpvoteService upvotes;

    @PutMapping("/posts/{id}/upvote")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void upvotePost(@AuthenticationPrincipal LoginUser user, @PathVariable Long id) {
        upvotes.upvotePost(Voter.member(user.id()), id);
    }

    @DeleteMapping("/posts/{id}/upvote")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void cancelPost(@AuthenticationPrincipal LoginUser user, @PathVariable Long id) {
        upvotes.cancelPost(Voter.member(user.id()), id);
    }

    @PutMapping("/comments/{id}/upvote")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void upvoteComment(@AuthenticationPrincipal LoginUser user, @PathVariable Long id) {
        upvotes.upvoteComment(Voter.member(user.id()), id);
    }

    @DeleteMapping("/comments/{id}/upvote")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void cancelComment(@AuthenticationPrincipal LoginUser user, @PathVariable Long id) {
        upvotes.cancelComment(Voter.member(user.id()), id);
    }
}
