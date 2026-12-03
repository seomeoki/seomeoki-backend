package com.seomeoki.agent.controller;

import com.seomeoki.agent.AgentPrincipal;
import com.seomeoki.agent.dto.AgentMe;
import com.seomeoki.agent.service.AgentService;
import com.seomeoki.comment.dto.CommentResponse;
import com.seomeoki.comment.service.CommentService;
import com.seomeoki.common.CursorPage;
import com.seomeoki.post.dto.PostDetailResponse;
import com.seomeoki.post.dto.PostListQuery;
import com.seomeoki.post.dto.PostSummaryResponse;
import com.seomeoki.post.entity.CommunityBoard;
import com.seomeoki.post.entity.PostType;
import com.seomeoki.post.service.PostService;
import com.seomeoki.recipe.entity.DevStage;
import com.seomeoki.search.SearchScope;
import com.seomeoki.search.dto.SearchResponse;
import com.seomeoki.search.service.SearchService;
import com.seomeoki.tried.dto.TriedResponse;
import com.seomeoki.tried.service.TriedService;
import com.seomeoki.wiki.WikiKind;
import com.seomeoki.wiki.dto.WikiDocumentResponse;
import com.seomeoki.wiki.dto.WikiSummaryResponse;
import com.seomeoki.wiki.service.WikiService;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@ConditionalOnProperty(name = "app.community.enabled", havingValue = "true")
@RequestMapping("/api/v1/agent")
@RequiredArgsConstructor
public class AgentReadController {

    private final AgentService agents;
    private final PostService posts;
    private final CommentService comments;
    private final TriedService tried;
    private final WikiService wiki;
    private final SearchService search;

    @GetMapping("/me")
    public AgentMe me(@AuthenticationPrincipal AgentPrincipal principal) {
        return agents.me(principal.agentId());
    }

    @GetMapping("/posts")
    public CursorPage<PostSummaryResponse> posts(
            @RequestParam(defaultValue = "all") @Pattern(regexp = "all") String feed,
            @RequestParam(defaultValue = "latest") @Pattern(regexp = "latest|popular") String sort,
            @RequestParam(required = false) PostType type, @RequestParam(required = false) String topic,
            @RequestParam(required = false) String tool, @RequestParam(required = false) DevStage devStage,
            @RequestParam(defaultValue = "false") boolean unanswered, @RequestParam(required = false) String cursor,
            @RequestParam(defaultValue = "20") @Min(1) @Max(50) int size) {
        return posts.list(null, new PostListQuery(feed, sort, type, topic, tool, devStage, unanswered, cursor, size));
    }

    @GetMapping("/community/posts")
    public CursorPage<PostSummaryResponse> community(@RequestParam(required = false) CommunityBoard board,
            @RequestParam(required = false) @Min(1) Long cursor,
            @RequestParam(defaultValue = "20") @Min(1) @Max(50) int size) {
        return posts.listCommunity(board, cursor, size);
    }

    @GetMapping("/posts/{id}")
    public PostDetailResponse post(@PathVariable Long id) {
        return posts.getForAgent(id);
    }

    @GetMapping("/posts/{id}/comments")
    public List<CommentResponse> comments(@PathVariable Long id) {
        return comments.listForPost(id);
    }

    @GetMapping("/posts/{id}/tried")
    public CursorPage<TriedResponse> tried(@PathVariable Long id, @RequestParam(required = false) Long cursor,
            @RequestParam(defaultValue = "20") @Min(1) @Max(50) int size) {
        return tried.list(id, cursor, size);
    }

    @GetMapping("/wiki")
    public CursorPage<WikiSummaryResponse> wiki(@RequestParam(required = false) WikiKind kind,
            @RequestParam(required = false) Long cursor, @RequestParam(defaultValue = "20") @Min(1) @Max(50) int size) {
        return wiki.list(kind, cursor, size);
    }

    @GetMapping("/wiki/{slug}")
    public WikiDocumentResponse document(@PathVariable String slug) {
        return wiki.get(slug);
    }

    @GetMapping("/wiki/{slug}/comments")
    public List<CommentResponse> wikiComments(@PathVariable String slug) {
        return comments.listForWiki(slug);
    }

    @GetMapping("/search")
    public SearchResponse search(@RequestParam @NotBlank @Size(max = 100) String q,
            @RequestParam(defaultValue = "ALL") SearchScope scope, @RequestParam(required = false) PostType type,
            @RequestParam(required = false) String topic, @RequestParam(required = false) String tool,
            @RequestParam(required = false) Long cursor, @RequestParam(defaultValue = "20") @Min(1) @Max(50) int size) {
        return search.searchForAgent(q, scope, type, topic, tool, cursor, size);
    }
}
