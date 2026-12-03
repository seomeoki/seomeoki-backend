package com.seomeoki.post.controller;

import com.seomeoki.auth.LoginUser;
import com.seomeoki.common.CursorPage;
import com.seomeoki.post.dto.PostCreateRequest;
import com.seomeoki.post.dto.PostDetailResponse;
import com.seomeoki.post.dto.PostSummaryResponse;
import com.seomeoki.post.dto.PostUpdateRequest;
import com.seomeoki.post.entity.PostType;
import com.seomeoki.recipe.entity.DevStage;
import com.seomeoki.post.service.PostService;
import com.seomeoki.wiki.dto.WikiSummaryResponse;
import com.seomeoki.wiki.service.WikiService;
import java.util.List;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import com.seomeoki.post.dto.PostListQuery;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/posts")
@RequiredArgsConstructor
public class PostController {

    private final PostService postService;
    private final WikiService wikiService;

    // topic과 tool은 slug
    @GetMapping
    public CursorPage<PostSummaryResponse> list(@AuthenticationPrincipal LoginUser loginUser,
            @RequestParam(defaultValue = "all") @Pattern(regexp = "all|following") String feed,
            @RequestParam(defaultValue = "latest") @Pattern(regexp = "latest|popular") String sort,
            @RequestParam(required = false) PostType type,
            @RequestParam(required = false) String topic,
            @RequestParam(required = false) String tool,
            @RequestParam(required = false) DevStage devStage,
            @RequestParam(defaultValue = "false") boolean unanswered,
            @RequestParam(required = false) String cursor,
            @RequestParam(defaultValue = "20") @Min(1) @Max(50) int size) {
        return postService.list(loginUser == null ? null : loginUser.id(),
                new PostListQuery(feed, sort, type, topic, tool, devStage, unanswered, cursor, size));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public PostDetailResponse create(@AuthenticationPrincipal LoginUser loginUser,
            @Valid @RequestBody PostCreateRequest req) {
        return postService.create(loginUser.id(), req);
    }

    @GetMapping("/{id}")
    public PostDetailResponse get(@AuthenticationPrincipal LoginUser loginUser, @PathVariable Long id) {
        return postService.get(id, loginUser == null ? null : loginUser.id());
    }

    @GetMapping("/{id}/wiki")
    public List<WikiSummaryResponse> relatedWiki(@PathVariable Long id) {
        postService.publishedRef(id);
        return wikiService.bySourcePost(id);
    }

    @PatchMapping("/{id}")
    public PostDetailResponse update(@AuthenticationPrincipal LoginUser loginUser, @PathVariable Long id,
            @Valid @RequestBody PostUpdateRequest req) {
        return postService.update(loginUser.id(), id, req);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@AuthenticationPrincipal LoginUser loginUser, @PathVariable Long id) {
        postService.delete(loginUser.id(), id);
    }
}
