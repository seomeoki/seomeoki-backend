package com.seomeoki.post.service;

import com.seomeoki.agent.repository.AgentWriteReceiptRepository;
import com.seomeoki.comment.entity.CommentStatus;
import com.seomeoki.comment.entity.CommentTargetType;
import com.seomeoki.comment.repository.CommentRepository;
import com.seomeoki.common.ApiException;
import com.seomeoki.common.CursorPage;
import com.seomeoki.common.ErrorResponse;
import com.seomeoki.common.SecretScanner;
import com.seomeoki.file.service.FileService;
import com.seomeoki.follow.service.FollowService;
import com.seomeoki.notification.NotificationTargetType;
import com.seomeoki.notification.NotificationType;
import com.seomeoki.notification.service.NotificationService;
import com.seomeoki.post.dto.CommunityPostRequest;
import com.seomeoki.post.dto.PostCreateRequest;
import com.seomeoki.post.dto.PostDetailResponse;
import com.seomeoki.post.dto.PostListQuery;
import com.seomeoki.post.dto.PostRef;
import com.seomeoki.post.dto.PostSummaryResponse;
import com.seomeoki.post.dto.PostToolRequest;
import com.seomeoki.post.dto.PostUpdateRequest;
import com.seomeoki.post.entity.CommunityBoard;
import com.seomeoki.post.entity.Post;
import com.seomeoki.post.entity.PostSpace;
import com.seomeoki.post.entity.PostStatus;
import com.seomeoki.post.entity.PostTool;
import com.seomeoki.post.entity.PostType;
import com.seomeoki.post.entity.Tag;
import com.seomeoki.post.repository.PostRepository;
import com.seomeoki.post.repository.TagRepository;
import com.seomeoki.reaction.repository.ReactionRepository;
import com.seomeoki.recipe.dto.RecipeRequest;
import com.seomeoki.recipe.entity.RecipeDetail;
import com.seomeoki.recipe.service.RecipeService;
import com.seomeoki.report.service.NewMemberLimitService;
import com.seomeoki.taxonomy.dto.TaxonomyItem;
import com.seomeoki.taxonomy.service.TaxonomyService;
import com.seomeoki.user.entity.User;
import com.seomeoki.user.repository.UserRepository;
import com.seomeoki.user.service.MemberMentions;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Limit;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class PostService {

    private static final int PIN_LIMIT = 3;
    private static final Pattern LINK = Pattern.compile("https?://\\S+");

    private final PostRepository postRepository;
    private final TagRepository tagRepository;
    private final UserRepository userRepository;
    private final RecipeService recipeService;
    private final FileService fileService;
    private final ReactionRepository reactionRepository;
    private final FollowService followService;
    private final TaxonomyService taxonomyService;
    private final NotificationService notificationService;
    private final NewMemberLimitService newMemberLimitService;
    private final AgentWriteReceiptRepository agentReceipts;
    private final CommentRepository comments;
    private final MemberMentions mentions;

    @Transactional
    public PostDetailResponse create(Long userId, PostCreateRequest req) {
        boolean recipe = req.type() == PostType.RECIPE;
        String body = req.body() == null ? "" : req.body();
        if (!recipe && body.isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_INPUT", "입력값을 확인해 주세요",
                    List.of(new ErrorResponse.FieldError("body", "공백일 수 없습니다")));
        }
        String title = blankToNull(req.title());
        checkTitle(req.type(), title);
        checkRecipeAllowed(req.type(), req.recipe());
        checkTopic(req.topicId());
        checkImages(userId, req.imageUrls());
        checkResultExample(req.type(), body, req.imageUrls());
        checkQuestionTopic(req.type(), req.topicId());
        checkSecrets(title, body, req.recipe(), Boolean.TRUE.equals(req.confirm()));
        RecipeRequest form = req.recipe();
        String linkText = form == null ? body
                : linkText(body, form.prompt(), form.steps(), form.resultLink(), form.troubleshooting());
        newMemberLimitService.checkPostAllowed(userId, linkText);
        checkQuestionAttemptsOffset(req.type(), body, req.questionAttemptsOffset());
        Post post = new Post(userRepository.getReferenceById(userId), req.type(), title, body,
                req.questionAttemptsOffset(), req.topicId(), usedRecipe(req.type(), req.usedRecipeId()));
        post.replaceTags(tags(req.tags()));
        post.replaceTools(tools(req.type(), req.tools() == null ? List.of() : req.tools()));
        post.replaceImages(req.imageUrls() == null ? List.of() : req.imageUrls());
        postRepository.save(post);
        notificationService.notifyMentions(body, userId, NotificationTargetType.POST, post.getId());
        RecipeDetail detail = recipe ? recipeService.save(post, req.recipe()) : null;
        return PostDetailResponse.from(post, detail, toolNames());
    }

    @Transactional
    public PostDetailResponse createCommunity(Long userId, CommunityPostRequest request) {
        String title = request.title().strip();
        checkImages(userId, request.imageUrls());
        checkSecrets(title, request.body(), null, Boolean.TRUE.equals(request.confirm()));
        newMemberLimitService.checkPostAllowed(userId, request.body());
        Post post = Post.community(userRepository.getReferenceById(userId), request.board(), title, request.body());
        post.replaceImages(request.imageUrls() == null ? List.of() : request.imageUrls());
        postRepository.save(post);
        notificationService.notifyMentions(request.body(), userId, NotificationTargetType.POST, post.getId());
        return PostDetailResponse.from(post, null, Map.of());
    }

    @Transactional(readOnly = true)
    public CursorPage<PostSummaryResponse> listCommunity(CommunityBoard board, Long cursor, int size) {
        List<Post> posts = postRepository.findCommunityPosts(PostStatus.PUBLISHED, board, cursor, Limit.of(size + 1));
        return CursorPage.of(posts.stream().map(p -> PostSummaryResponse.from(p, null, Map.of())).toList(),
                size, p -> p.id().toString());
    }

    // 로그인한 회원이면 좋아요와 저장 여부를 함께 담는다
    @Transactional(readOnly = true)
    // 삭제된 글은 410, 숨긴 글은 403. 숨긴 글도 작성자와 운영자에게는 상태와 사유를 담아 보여 준다
    public PostDetailResponse get(Long id, Long viewerId) {
        return detail(find(id), viewerId);
    }

    @Transactional(readOnly = true)
    public PostDetailResponse getForAgent(Long id) {
        Post post = find(id);
        if (post.getStatus() == PostStatus.HIDDEN) {
            throw notFound();
        }
        return detail(post, null);
    }

    private PostDetailResponse detail(Post post, Long viewerId) {
        Long id = post.getId();
        if (post.getStatus() == PostStatus.DELETED) {
            throw new ApiException(HttpStatus.GONE, "POST_DELETED", "삭제된 글입니다");
        }
        Long authorId = post.getAuthor().getId();
        if (post.getStatus() == PostStatus.HIDDEN && !authorId.equals(viewerId) && !isAdmin(viewerId)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "POST_HIDDEN", "숨겨진 글입니다");
        }
        PostDetailResponse.Viewer viewer = viewerId == null ? null : new PostDetailResponse.Viewer(
                reactionRepository.exists(ReactionRepository.Kind.LIKE, viewerId, id),
                reactionRepository.exists(ReactionRepository.Kind.SAVE, viewerId, id),
                !authorId.equals(viewerId) && followService.stats(authorId, viewerId).following(),
                reactionRepository.upvoted(viewerId, "POST", id));
        var detail = PostDetailResponse.from(post, recipeOf(post), toolNames());
        var nicknames = post.getAgent() == null || detail.body() == null ? null : mentions.resolve(MemberMentions.extract(detail.body()));
        return detail.with(newMemberLimitService.isNewMember(authorId), viewer, nicknames);
    }

    // UserService가 이 서비스를 쓰므로 순환을 피하려고 회원 저장소로 직접 확인한다
    private boolean isAdmin(Long userId) {
        return userId != null && userRepository.findById(userId)
                .map(User::hasAdminAccess).orElse(false);
    }

    @Transactional(readOnly = true)
    public CursorPage<PostSummaryResponse> list(Long viewerId, PostListQuery q) {
        boolean following = "following".equals(q.feed());
        if (following && viewerId == null) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", "로그인이 필요합니다");
        }
        List<Long> authorIds = following ? followService.followeeIds(viewerId) : List.of();
        if (following && authorIds.isEmpty()) {
            return new CursorPage<>(List.of(), null);
        }
        // in 조건이 비지 않도록 쓰지 않을 때도 값 하나를 넣는다
        List<Long> authors = following ? authorIds : List.of(-1L);
        Long topicId = q.topic() == null ? null : topicIdOf(q.topic());
        Long toolId = q.tool() == null ? null : toolIdOf(q.tool());
        Limit limit = Limit.of(q.size() + 1);
        // 필터 없는 전체 피드에서는 고정 글을 첫 쪽 맨 위에 따로 두고 아래 목록에서 뺀다
        boolean pinnedOnTop = !following && q.type() == null && topicId == null && toolId == null
                && q.devStage() == null && !q.unanswered();
        if ("popular".equals(q.sort())) {
            Integer score = null;
            Long id = null;
            if (q.cursor() != null) {
                String[] parts = q.cursor().split("_");
                try {
                    score = Integer.valueOf(parts[0]);
                    id = Long.valueOf(parts[1]);
                } catch (RuntimeException e) {
                    throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_CURSOR", "목록 위치가 올바르지 않습니다");
                }
            }
            List<Post> posts = postRepository.findPopular(PostStatus.PUBLISHED, q.type(), topicId, toolId, q.devStage(), q.unanswered(),
                    following, pinnedOnTop, authors, score, id, limit);
            Map<Long, Integer> scores = posts.stream()
                    .collect(Collectors.toMap(Post::getId, Post::getPopularityScore));
            return withPinned(CursorPage.of(summarize(posts), q.size(), p -> scores.get(p.id()) + "_" + p.id()),
                    pinnedOnTop && q.cursor() == null);
        }
        Long cursor;
        try {
            cursor = q.cursor() == null ? null : Long.valueOf(q.cursor());
        } catch (NumberFormatException e) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_CURSOR", "목록 위치가 올바르지 않습니다");
        }
        List<Post> posts = postRepository.findLatest(PostStatus.PUBLISHED, q.type(), topicId, toolId, q.devStage(), q.unanswered(),
                following, pinnedOnTop, authors, cursor, limit);
        return withPinned(CursorPage.of(summarize(posts), q.size(), p -> String.valueOf(p.id())),
                pinnedOnTop && q.cursor() == null);
    }

    // ponytail: 고정 글 개수는 결정 전이라 제한하지 않는다. 정해지면 findPinned에 Limit을 건다
    private CursorPage<PostSummaryResponse> withPinned(CursorPage<PostSummaryResponse> page, boolean firstPage) {
        if (!firstPage) {
            return page;
        }
        List<PostSummaryResponse> pinned = summarize(postRepository.findPinned(PostStatus.PUBLISHED));
        if (pinned.isEmpty()) {
            return page;
        }
        List<PostSummaryResponse> items = new ArrayList<>(pinned);
        items.addAll(page.items());
        return new CursorPage<>(items, page.nextCursor());
    }

    // 주소에 쓰는 주제 slug를 id로 바꾼다
    public Long topicIdOf(String slug) {
        return taxonomyService.topics().stream().filter(t -> t.slug().equals(slug)).findFirst()
                .map(TaxonomyItem::id)
                .orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST, "TOPIC_NOT_FOUND", "주제를 찾을 수 없습니다"));
    }

    // 프로필 작성 글 탭
    @Transactional(readOnly = true)
    public CursorPage<PostSummaryResponse> listByAuthor(Long authorId, PostType type, Long cursor, int size) {
        List<Post> posts = postRepository.findByAuthor(authorId, PostStatus.PUBLISHED, type, cursor,
                Limit.of(size + 1));
        return CursorPage.of(summarize(posts), size, p -> String.valueOf(p.id()));
    }

    // 검색처럼 id 목록을 먼저 정한 곳에서 쓴다. 게시 상태만, 받은 순서대로 돌려준다
    @Transactional(readOnly = true)
    public List<PostSummaryResponse> summaries(List<Long> ids) {
        if (ids.isEmpty()) {
            return List.of();
        }
        return summarize(ids.stream()
                .map(postRepository.findAllWithAuthor(ids, PostStatus.PUBLISHED).stream()
                        .collect(Collectors.toMap(Post::getId, Function.identity()))::get)
                .filter(Objects::nonNull)
                .toList());
    }

    private List<PostSummaryResponse> summarize(List<Post> posts) {
        Map<Long, RecipeDetail> recipes = recipeService.findAll(posts.stream()
                .filter(p -> p.getType() == PostType.RECIPE).map(Post::getId).toList());
        Map<Long, TaxonomyItem> tools = toolNames();
        return posts.stream().map(p -> PostSummaryResponse.from(p, recipes.get(p.getId()), tools)).toList();
    }

    @Transactional
    public PostDetailResponse update(Long userId, Long id, PostUpdateRequest req) {
        Post post = ownPost(userId, findForUpdate(id));
        if (post.getAgent() != null) {
            throw new ApiException(HttpStatus.FORBIDDEN, "NOT_POST_AUTHOR", "에이전트가 쓴 글은 수정할 수 없습니다");
        }
        if (post.getSpace() == PostSpace.COMMUNITY) {
            req.validateCommunityFields();
        }
        checkRecipeAllowed(post.getType(), req.getRecipe());
        checkTopic(req.getTopicId());
        checkImages(userId, req.getImageUrls());
        checkSecrets(req.getTitle(), req.getBody(), req.getRecipe(), Boolean.TRUE.equals(req.getConfirm()));
        RecipeDetail detail = recipeOf(post);
        boolean checkLinks = req.getBody() != null || req.getRecipe() != null;
        String previousLinkText = checkLinks ? linkText(post.getBody(), detail) : null;
        if (req.isTitleProvided()) {
            String title = blankToNull(req.getTitle());
            checkTitle(post.getType(), title);
            post.changeTitle(title);
        }
        checkQuestionAttemptsOffset(post.getType(), req.getBody(), req.getQuestionAttemptsOffset());
        if (req.getBody() != null) {
            post.changeBody(req.getBody(), req.getQuestionAttemptsOffset());
        }
        if (req.isTopicIdProvided()) {
            if (post.getType() == PostType.RECIPE && req.getTopicId() == null) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "TOPIC_REQUIRED", "레시피는 주제를 골라야 합니다");
            }
            post.changeTopic(req.getTopicId());
        }
        if (req.isUsedRecipeIdProvided()) {
            post.changeUsedRecipe(usedRecipe(post.getType(), req.getUsedRecipeId()));
        }
        if (req.getTags() != null) {
            post.replaceTags(tags(req.getTags()));
        }
        if (req.getTools() != null) {
            post.replaceTools(tools(post.getType(), req.getTools()));
        }
        if (req.getImageUrls() != null) {
            post.replaceImages(req.getImageUrls());
        }
        if (req.getRecipe() != null) {
            detail = recipeService.save(post, req.getRecipe());
        }
        checkResultExample(post.getType(), post.getBody(), post.getImageUrls());
        checkQuestionTopic(post.getType(), post.getTopicId());
        if (checkLinks) {
            String nextLinkText = linkText(post.getBody(), detail);
            if (!nextLinkText.equals(previousLinkText)) {
                newMemberLimitService.checkLinksAllowed(userId, nextLinkText);
            }
        }
        postRepository.flush();
        if (req.getBody() != null) {
            notificationService.notifyMentions(req.getBody(), userId, NotificationTargetType.POST, id);
        }
        return PostDetailResponse.from(post, detail, toolNames());
    }

    @Transactional
    public void delete(Long userId, Long id) {
        Post post = ownPost(userId, findForUpdate(id));
        boolean hasPublishedComments = post.getAgent() != null &&
                comments.existsByTargetTypeAndTargetIdAndStatus(CommentTargetType.POST, id, CommentStatus.PUBLISHED);
        post.deleteByOwner(hasPublishedComments);
        if (post.getAgent() != null) {
            agentReceipts.redactPost(post);
        }
    }

    // 아래는 운영 처리용. 작성자를 확인하지 않는다

    @Transactional
    public void hide(Long id) {
        hide(id, null);
    }

    @Transactional
    public void hide(Long id, String reason) {
        findForUpdate(id).hide(reason);
    }

    // 숨긴 글을 다시 게시한다
    @Transactional
    public void republish(Long id) {
        findForUpdate(id).republish();
    }

    @Transactional
    public void delete(Long id) {
        findForUpdate(id).delete();
    }

    @Transactional
    // 게시 중인 고정 글은 PIN_LIMIT개까지. 이미 고정된 글을 다시 고정하는 것은 센 수에 넣지 않는다
    public void pin(Long id, boolean pinned) {
        Post post = find(id);
        if (post.getSpace() == PostSpace.COMMUNITY) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_INPUT", "커뮤니티 글은 고정할 수 없습니다");
        }
        if (pinned && post.getPinnedAt() == null
                && postRepository.countByStatusAndPinnedAtIsNotNull(PostStatus.PUBLISHED) >= PIN_LIMIT) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "PIN_LIMIT_EXCEEDED",
                    "고정 글은 " + PIN_LIMIT + "개까지 둘 수 있습니다");
        }
        post.pin(pinned);
    }

    // 탈퇴하며 글 삭제를 고른 회원의 글을 모두 삭제 상태로 바꾼다
    @Transactional
    public int deleteAllByAuthor(Long authorId) {
        return postRepository.markAllDeletedByAuthor(authorId, PostStatus.DELETED);
    }

    // 댓글처럼 글에 딸린 기능이 대상 글을 확인할 때 쓴다. 게시 중이 아니면 404
    @Transactional(readOnly = true)
    public PostRef publishedRef(Long id) {
        return PostRef.from(requirePublished(find(id)));
    }

    @Transactional
    public PostRef publishedRefForUpdate(Long id) {
        Post post = requirePublished(findForUpdate(id));
        if (post.getRemovedByOwnerAt() != null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "POST_REMOVED_BY_OWNER", "소유자가 지운 글에는 댓글을 쓸 수 없습니다");
        }
        return PostRef.from(post);
    }

    @Transactional
    public void addCommentCount(Long id, int delta) {
        postRepository.addCommentCount(id, delta);
    }

    @Transactional
    public void addLikeCount(Long id, int delta) {
        postRepository.addLikeCount(id, delta);
    }

    @Transactional
    public void addSaveCount(Long id, int delta) {
        postRepository.addSaveCount(id, delta);
    }

    // 채택된 댓글이 지워지면 질문을 다시 답변을 기다리는 상태로 돌린다
    @Transactional
    public void clearAccepted(Long postId, Long commentId) {
        postRepository.clearAccepted(postId, commentId);
    }

    // 질문 작성자만 채택한다. 댓글 확인은 댓글 기능이 먼저 한다
    @Transactional
    public void accept(Long userId, Long postId, Long commentId) {
        Post post = ownPost(userId, find(postId));
        if (post.getType() != PostType.QUESTION) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "NOT_QUESTION", "질문 글에서만 답변을 채택할 수 있습니다");
        }
        post.accept(commentId);
    }

    @Transactional(readOnly = true)
    public Optional<Long> findAuthorId(Long id) {
        return postRepository.findAuthorId(id);
    }

    private Post find(Long id) {
        return postRepository.findById(id)
                .orElseThrow(PostService::notFound);
    }

    private Post findForUpdate(Long id) {
        return postRepository.findForUpdate(id).orElseThrow(PostService::notFound);
    }

    private static ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "POST_NOT_FOUND", "글을 찾을 수 없습니다");
    }

    private Post requirePublished(Post post) {
        if (!post.isPublished()) {
            throw notFound();
        }
        return post;
    }

    private Post ownPost(Long userId, Post post) {
        requirePublished(post);
        if (!post.isWrittenBy(userId)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "NOT_POST_AUTHOR", "작성자만 할 수 있습니다");
        }
        return post;
    }

    private RecipeDetail recipeOf(Post post) {
        return post.getType() == PostType.RECIPE ? recipeService.find(post.getId()).orElse(null) : null;
    }

    private static void checkRecipeAllowed(PostType type, RecipeRequest recipe) {
        if (recipe != null && type != PostType.RECIPE) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "RECIPE_NOT_ALLOWED", "레시피 양식은 레시피 글에만 넣을 수 있습니다");
        }
    }

    // 같은 도구가 두 번 오면 앞의 것만 쓴다. 레시피는 도구가 하나 이상 있어야 한다
    private List<PostTool> tools(PostType type, List<PostToolRequest> requested) {
        Map<Long, PostTool> unique = new LinkedHashMap<>();
        requested.forEach(t -> unique.putIfAbsent(t.toolId(), new PostTool(t.toolId(),
                t.modelName() == null || t.modelName().isBlank() ? null : t.modelName().strip())));
        if ((type == PostType.RECIPE || type == PostType.QUESTION) && unique.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "TOOL_REQUIRED", "레시피와 질문은 사용한 도구를 골라야 합니다");
        }
        if (type == PostType.RECIPE && unique.values().stream().anyMatch(tool -> tool.modelName() == null)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "MODEL_NAME_REQUIRED", "레시피는 사용한 모델명을 입력해야 합니다");
        }
        if (!unique.isEmpty()) {
            taxonomyService.activeTools(unique.keySet());
        }
        return List.copyOf(unique.values());
    }

    private Map<Long, TaxonomyItem> toolNames() {
        return taxonomyService.tools().stream().collect(Collectors.toMap(TaxonomyItem::id, Function.identity()));
    }

    // 주소에 쓰는 도구 slug를 id로 바꾼다
    private Long toolIdOf(String slug) {
        return taxonomyService.tools().stream().filter(t -> t.slug().equals(slug)).findFirst()
                .map(TaxonomyItem::id)
                .orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST, "TOOL_NOT_FOUND", "도구를 찾을 수 없습니다"));
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.strip();
    }

    // 레시피와 질문은 제목이 있어야 한다. 이야기, 팁, 결과물은 없어도 된다
    private static void checkTitle(PostType type, String title) {
        if (title == null && (type == PostType.RECIPE || type == PostType.QUESTION)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_INPUT", "입력값을 확인해 주세요",
                    List.of(new ErrorResponse.FieldError("title", "공백일 수 없습니다")));
        }
    }

    // 결과물은 이미지나 본문 속 링크 중 하나가 있어야 한다
    private static void checkResultExample(PostType type, String body, List<String> imageUrls) {
        boolean hasImage = imageUrls != null && !imageUrls.isEmpty();
        if (type == PostType.RESULT && !hasImage && (body == null || !LINK.matcher(body).find())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "RESULT_EXAMPLE_REQUIRED",
                    "결과물에는 이미지나 본문 속 링크 중 하나를 넣어 주세요");
        }
    }

    // 질문도 레시피처럼 주제가 필수다. 레시피는 레시피 기능에서 확인한다
    private static void checkQuestionTopic(PostType type, Long topicId) {
        if (type == PostType.QUESTION && topicId == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "TOPIC_REQUIRED", "질문은 주제를 골라야 합니다");
        }
    }

    private static void checkQuestionAttemptsOffset(PostType type, String body, Integer offset) {
        if (offset == null) {
            return;
        }
        String heading = "\n\n## 해 본 것\n\n";
        if (type != PostType.QUESTION || body == null || offset <= 0 || !body.startsWith(heading, offset)
                || body.substring(0, offset).isBlank() || body.substring(offset + heading.length()).isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_INPUT", "질문 본문의 해 본 것 위치를 확인해 주세요",
                    List.of(new ErrorResponse.FieldError("questionAttemptsOffset", "본문의 해 본 것 구분 위치가 올바르지 않습니다")));
        }
    }

    private void checkTopic(Long topicId) {
        if (topicId != null) {
            taxonomyService.activeTopics(List.of(topicId));
        }
    }

    // 이미지는 업로드 주소로 우리 저장소에 올린 것만 받는다
    private void checkImages(Long userId, List<String> urls) {
        if (urls != null && !urls.stream().distinct().allMatch(url -> fileService.ownsUploadedImage(userId, url))) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_IMAGE_URL", "업로드한 이미지만 넣을 수 있습니다");
        }
    }

    private static String linkText(String body, RecipeDetail recipe) {
        return recipe == null ? body
                : linkText(body, recipe.getPrompt(), recipe.getSteps(), recipe.getResultLink(), recipe.getTroubleshooting());
    }

    private static String linkText(String body, String prompt, List<String> steps, String resultLink, String troubleshooting) {
        Stream<String> fields = Stream.of(body, prompt, resultLink, troubleshooting);
        return Stream.concat(fields, steps == null ? Stream.empty() : steps.stream())
                .filter(Objects::nonNull).collect(Collectors.joining("\n"));
    }

    private static void checkSecrets(String title, String body, RecipeRequest recipe, boolean confirm) {
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put("title", title);
        fields.put("body", body);
        if (recipe != null) {
            fields.put("recipe.summary", recipe.summary());
            fields.put("recipe.prerequisites", recipe.prerequisites());
            fields.put("recipe.prompt", recipe.prompt());
            fields.put("recipe.resultText", recipe.resultText());
            fields.put("recipe.troubleshooting", recipe.troubleshooting());
            List<String> steps = recipe.steps() == null ? List.of() : recipe.steps();
            for (int i = 0; i < steps.size(); i++) {
                fields.put("recipe.steps[" + i + "]", steps.get(i));
            }
        }
        SecretScanner.check(fields, confirm);
    }

    // 결과물만 사용한 레시피를 연결할 수 있다
    private Post usedRecipe(PostType type, Long recipeId) {
        if (recipeId == null) {
            return null;
        }
        if (type != PostType.RESULT) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "USED_RECIPE_NOT_ALLOWED", "결과물만 레시피를 연결할 수 있습니다");
        }
        Post recipe = postRepository.findById(recipeId)
                .filter(p -> p.isPublished() && p.getType() == PostType.RECIPE)
                .orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST, "USED_RECIPE_NOT_FOUND",
                        "연결할 레시피를 찾을 수 없습니다"));
        return recipe;
    }

    // ponytail: 같은 새 태그를 동시에 만들면 한쪽이 고유 제약 위반으로 실패한다. 잦아지면 insert on conflict로 바꾼다
    private List<Tag> tags(List<String> names) {
        if (names == null || names.isEmpty()) {
            return List.of();
        }
        LinkedHashSet<String> wanted = names.stream()
                .map(n -> n.strip().replaceFirst("^#", "").strip())
                .filter(n -> !n.isEmpty())
                .collect(Collectors.toCollection(LinkedHashSet::new));
        Map<String, Tag> existing = tagRepository.findByNameIn(wanted).stream()
                .collect(Collectors.toMap(Tag::getName, Function.identity()));
        return wanted.stream()
                .map(n -> existing.computeIfAbsent(n, k -> tagRepository.save(new Tag(k))))
                .toList();
    }
}
