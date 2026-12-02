package com.seomeoki.user.controller;

import com.seomeoki.auth.LoginUser;
import com.seomeoki.common.CursorPage;
import com.seomeoki.follow.dto.PersonResponse;
import com.seomeoki.follow.service.FollowService;
import com.seomeoki.post.dto.AuthorResponse;
import com.seomeoki.post.dto.PostSummaryResponse;
import com.seomeoki.post.entity.PostType;
import com.seomeoki.post.service.PostService;
import com.seomeoki.tried.dto.UserTriedResponse;
import com.seomeoki.tried.service.TriedService;
import com.seomeoki.user.service.UserService;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import java.util.List;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

// 프로필 탭과 사람 목록
@RestController
@RequestMapping("/api/v1/users")
public class UserActivityController {

    private final UserService userService;
    private final PostService postService;
    private final TriedService triedService;
    private final FollowService followService;

    public UserActivityController(UserService userService, PostService postService, TriedService triedService,
            FollowService followService) {
        this.userService = userService;
        this.postService = postService;
        this.triedService = triedService;
        this.followService = followService;
    }

    // 멘션 후보. 정상 회원만 호출할 수 있다(SecurityConfig)
    @GetMapping
    public List<AuthorResponse> search(@RequestParam @NotBlank String q) {
        return userService.mentionCandidates(q);
    }

    // 최대 10명, 본인과 이미 팔로우한 사람은 뺀다
    @GetMapping("/recommended")
    public List<PersonResponse> recommended(@AuthenticationPrincipal LoginUser loginUser) {
        return userService.recommended(viewer(loginUser));
    }

    @GetMapping("/{nickname}/posts")
    public CursorPage<PostSummaryResponse> posts(@PathVariable String nickname,
            @RequestParam(required = false) PostType type,
            @RequestParam(required = false) Long cursor,
            @RequestParam(defaultValue = "20") @Min(1) @Max(50) int size) {
        return postService.listByAuthor(userService.getByNickname(nickname).getId(), type, cursor, size);
    }

    @GetMapping("/{nickname}/tried")
    public CursorPage<UserTriedResponse> tried(@PathVariable String nickname,
            @RequestParam(required = false) Long cursor,
            @RequestParam(defaultValue = "20") @Min(1) @Max(50) int size) {
        return triedService.listByUser(userService.getByNickname(nickname).getId(), cursor, size);
    }

    @GetMapping("/{nickname}/followers")
    public CursorPage<PersonResponse> followers(@AuthenticationPrincipal LoginUser loginUser,
            @PathVariable String nickname,
            @RequestParam(required = false) Long cursor,
            @RequestParam(defaultValue = "20") @Min(1) @Max(50) int size) {
        return followService.followers(userService.getByNickname(nickname).getId(), viewer(loginUser), cursor, size);
    }

    @GetMapping("/{nickname}/following")
    public CursorPage<PersonResponse> following(@AuthenticationPrincipal LoginUser loginUser,
            @PathVariable String nickname,
            @RequestParam(required = false) Long cursor,
            @RequestParam(defaultValue = "20") @Min(1) @Max(50) int size) {
        return followService.following(userService.getByNickname(nickname).getId(), viewer(loginUser), cursor, size);
    }

    private static Long viewer(LoginUser loginUser) {
        return loginUser == null ? null : loginUser.id();
    }
}
