package com.seomeoki.post.service;

import com.seomeoki.common.ApiException;
import com.seomeoki.common.CursorPage;
import com.seomeoki.common.SecretScanner;
import com.seomeoki.post.dto.PostCreateRequest;
import com.seomeoki.post.dto.PostDetailResponse;
import com.seomeoki.post.dto.PostSummaryResponse;
import com.seomeoki.post.dto.PostUpdateRequest;
import com.seomeoki.post.entity.Post;
import com.seomeoki.post.entity.PostStatus;
import com.seomeoki.post.entity.PostType;
import com.seomeoki.post.entity.Tag;
import com.seomeoki.post.repository.PostRepository;
import com.seomeoki.post.repository.TagRepository;
import com.seomeoki.user.repository.UserRepository;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Limit;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class PostService {

    private final PostRepository postRepository;
    private final TagRepository tagRepository;
    private final UserRepository userRepository;

    @Transactional
    public PostDetailResponse create(Long userId, PostCreateRequest req) {
        // 레시피는 양식 항목이 필요해 레시피 기능에서 따로 받는다
        if (req.type() == PostType.RECIPE) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "RECIPE_NOT_SUPPORTED", "레시피는 아직 작성할 수 없습니다");
        }
        checkSecrets(req.title(), req.body(), Boolean.TRUE.equals(req.confirm()));
        Post post = new Post(userRepository.getReferenceById(userId), req.type(), req.title(), req.body(),
                req.topicId(), usedRecipe(req.type(), req.usedRecipeId()));
        post.replaceTags(tags(req.tags()));
        post.replaceImages(req.imageUrls() == null ? List.of() : req.imageUrls());
        return PostDetailResponse.from(postRepository.save(post));
    }

    @Transactional(readOnly = true)
    public PostDetailResponse get(Long id) {
        return PostDetailResponse.from(published(id));
    }

    @Transactional(readOnly = true)
    public CursorPage<PostSummaryResponse> list(PostType type, Long topicId, boolean unanswered, Long cursor,
            int size) {
        List<PostSummaryResponse> fetched = postRepository
                .findLatest(PostStatus.PUBLISHED, cursor, type, topicId, unanswered, Limit.of(size + 1))
                .stream().map(PostSummaryResponse::from).toList();
        return CursorPage.of(fetched, size, p -> String.valueOf(p.id()));
    }

    @Transactional
    public PostDetailResponse update(Long userId, Long id, PostUpdateRequest req) {
        Post post = ownPost(userId, id);
        checkSecrets(req.title(), req.body(), Boolean.TRUE.equals(req.confirm()));
        if (req.title() != null) {
            post.changeTitle(req.title());
        }
        if (req.body() != null) {
            post.changeBody(req.body());
        }
        if (req.topicId() != null) {
            post.changeTopic(req.topicId());
        }
        if (req.usedRecipeId() != null) {
            post.changeUsedRecipe(usedRecipe(post.getType(), req.usedRecipeId()));
        }
        if (req.tags() != null) {
            post.replaceTags(tags(req.tags()));
        }
        if (req.imageUrls() != null) {
            post.replaceImages(req.imageUrls());
        }
        postRepository.flush();
        return PostDetailResponse.from(post);
    }

    @Transactional
    public void delete(Long userId, Long id) {
        ownPost(userId, id).changeStatus(PostStatus.DELETED);
    }

    // 아래는 운영 처리용. 작성자를 확인하지 않는다

    @Transactional
    public void hide(Long id) {
        find(id).changeStatus(PostStatus.HIDDEN);
    }

    @Transactional
    public void delete(Long id) {
        find(id).changeStatus(PostStatus.DELETED);
    }

    @Transactional
    public void pin(Long id, boolean pinned) {
        find(id).pin(pinned);
    }

    // 탈퇴하며 글 삭제를 고른 회원의 글을 모두 삭제 상태로 바꾼다
    @Transactional
    public int deleteAllByAuthor(Long authorId) {
        return postRepository.markAllDeletedByAuthor(authorId, PostStatus.DELETED);
    }

    @Transactional(readOnly = true)
    public Optional<Long> findAuthorId(Long id) {
        return postRepository.findAuthorId(id);
    }

    private Post find(Long id) {
        return postRepository.findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "POST_NOT_FOUND", "글을 찾을 수 없습니다"));
    }

    private Post published(Long id) {
        Post post = find(id);
        if (!post.isPublished()) {
            throw new ApiException(HttpStatus.NOT_FOUND, "POST_NOT_FOUND", "글을 찾을 수 없습니다");
        }
        return post;
    }

    private Post ownPost(Long userId, Long id) {
        Post post = published(id);
        if (!post.isWrittenBy(userId)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "NOT_POST_AUTHOR", "작성자만 할 수 있습니다");
        }
        return post;
    }

    private static void checkSecrets(String title, String body, boolean confirm) {
        Map<String, String> fields = new HashMap<>();
        fields.put("title", title);
        fields.put("body", body);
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
