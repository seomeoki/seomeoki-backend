package com.seomeoki.recipe.service;

import com.seomeoki.common.ApiException;
import com.seomeoki.post.entity.Post;
import com.seomeoki.recipe.dto.RecipeRequest;
import com.seomeoki.recipe.dto.RecipeResponse;
import com.seomeoki.recipe.entity.CopyEvent;
import com.seomeoki.recipe.entity.RecipeDetail;
import com.seomeoki.recipe.repository.CopyEventRepository;
import com.seomeoki.recipe.repository.RecipeDetailRepository;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class RecipeService {

    private final RecipeDetailRepository recipeRepository;
    private final CopyEventRepository copyEventRepository;

    // 글 저장과 같은 트랜잭션에서 부른다
    @Transactional
    public RecipeDetail save(Post post, RecipeRequest req) {
        if (req == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "RECIPE_REQUIRED", "레시피 양식을 채워 주세요");
        }
        if (post.getTopicId() == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "TOPIC_REQUIRED", "레시피는 주제를 골라야 합니다");
        }
        if (isBlank(req.resultText()) && isBlank(req.resultLink()) && post.getImageUrls().isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "RESULT_EXAMPLE_REQUIRED",
                    "결과 예시로 이미지, 글, 링크 중 하나를 넣어 주세요");
        }
        RecipeDetail recipe = recipeRepository.findById(post.getId()).orElseGet(() -> new RecipeDetail(post));
        recipe.fill(req.summary(), req.difficulty(), req.devStage(), req.prerequisites(), req.prompt(),
                req.steps() == null ? List.of() : req.steps(), req.resultText(), req.resultLink(),
                req.troubleshooting());
        return recipeRepository.save(recipe);
    }

    @Transactional(readOnly = true)
    public Optional<RecipeDetail> find(Long postId) {
        return recipeRepository.findById(postId);
    }

    @Transactional(readOnly = true)
    public Map<Long, RecipeDetail> findAll(Collection<Long> postIds) {
        return recipeRepository.findAllById(postIds).stream()
                .collect(Collectors.toMap(RecipeDetail::getPostId, Function.identity()));
    }

    // 작성자가 레시피를 다시 해 보고 그대로 된다고 확인했을 때
    @Transactional
    public RecipeResponse verify(Long userId, Long postId) {
        RecipeDetail recipe = published(postId);
        if (!recipe.getPost().isWrittenBy(userId)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "NOT_POST_AUTHOR", "작성자만 할 수 있습니다");
        }
        recipe.markVerified();
        return RecipeResponse.from(recipe);
    }

    @Transactional(readOnly = true)
    public void checkPublished(Long postId) {
        published(postId);
    }

    // 써봤어요를 남길 때 요약 수치를 갱신한다
    @Transactional
    public void recordTried(Long postId, Long userId, boolean success) {
        RecipeDetail recipe = published(postId);
        recipe.recordTried(success, recipe.getPost().isWrittenBy(userId));
    }

    // 최근 써봤어요가 연달아 실패했을 때 써봤어요 기능이 부른다
    @Transactional
    public void markMayNotWork(Long postId) {
        published(postId).markMayNotWork();
    }

    // 로그인 없이도 기록한다. 기록 실패가 복사를 막지 않도록 프론트엔드는 결과를 기다리지 않는다
    @Transactional
    public void recordCopy(Long postId, Long userId, String visitorKey) {
        published(postId);
        copyEventRepository.save(new CopyEvent(postId, userId, userId == null ? visitorKey : null));
    }

    private RecipeDetail published(Long postId) {
        return recipeRepository.findById(postId)
                .filter(r -> r.getPost().isPublished())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "RECIPE_NOT_FOUND", "레시피를 찾을 수 없습니다"));
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }
}
