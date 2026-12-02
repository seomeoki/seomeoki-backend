package com.seomeoki.follow.controller;

import com.seomeoki.auth.LoginUser;
import com.seomeoki.follow.service.FollowService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/users/{nickname}/follow")
public class FollowController {

    private final FollowService followService;

    public FollowController(FollowService followService) {
        this.followService = followService;
    }

    @PutMapping
    public ResponseEntity<Void> follow(@AuthenticationPrincipal LoginUser loginUser, @PathVariable String nickname) {
        followService.follow(loginUser.id(), nickname);
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping
    public ResponseEntity<Void> unfollow(@AuthenticationPrincipal LoginUser loginUser, @PathVariable String nickname) {
        followService.unfollow(loginUser.id(), nickname);
        return ResponseEntity.noContent().build();
    }
}
