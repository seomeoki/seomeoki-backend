package com.seomeoki.tried.service;

import com.seomeoki.common.ApiException;
import com.seomeoki.common.CursorPage;
import com.seomeoki.common.SecretScanner;
import com.seomeoki.file.service.FileService;
import com.seomeoki.notification.NotificationTargetType;
import com.seomeoki.notification.NotificationType;
import com.seomeoki.notification.service.NotificationService;
import com.seomeoki.recipe.config.RecipeFreshnessProperties;
import com.seomeoki.recipe.service.RecipeService;
import com.seomeoki.taxonomy.service.TaxonomyService;
import com.seomeoki.tried.dto.TriedRequest;
import com.seomeoki.tried.dto.TriedResponse;
import com.seomeoki.tried.dto.UserTriedResponse;
import com.seomeoki.tried.entity.Tried;
import com.seomeoki.tried.repository.TriedRepository;
import com.seomeoki.user.repository.UserRepository;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Limit;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class TriedService {

    private final TriedRepository triedRepository;
    private final RecipeService recipeService;
    private final FileService fileService;
    private final UserRepository userRepository;
    private final TaxonomyService taxonomyService;
    private final RecipeFreshnessProperties freshness;
    private final NotificationService notificationService;

    @Transactional(readOnly = true)
    public CursorPage<TriedResponse> list(Long postId, Long cursor, int size) {
        recipeService.checkPublished(postId);
        List<TriedResponse> fetched = triedRepository.findPage(postId, cursor, Limit.of(size + 1)).stream()
                .map(TriedResponse::from).toList();
        return CursorPage.of(fetched, size, t -> String.valueOf(t.id()));
    }

    @Transactional(readOnly = true)
    public CursorPage<UserTriedResponse> listByUser(Long userId, Long cursor, int size) {
        List<UserTriedResponse> fetched = triedRepository.findByUser(userId, cursor, Limit.of(size + 1)).stream()
                .map(row -> UserTriedResponse.from((Tried) row[0], (String) row[1])).toList();
        return CursorPage.of(fetched, size, t -> String.valueOf(t.id()));
    }

    @Transactional
    public TriedResponse create(Long userId, Long postId, TriedRequest req) {
        Long recipeAuthorId = recipeService.lockForTried(postId);
        if (recipeAuthorId.equals(userId)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "CANNOT_TRY_OWN", "자기 레시피에는 써봤어요를 남길 수 없습니다");
        }
        validate(userId, req);
        Tried tried = triedRepository.save(new Tried(postId, userRepository.getReferenceById(userId), req.success(),
                req.toolId(), req.note(), req.imageUrl()));
        refreshSummary(postId, req.success());
        notificationService.notify(recipeAuthorId, NotificationType.TRIED, userId, NotificationTargetType.POST, postId);
        return TriedResponse.from(tried);
    }

    // 남긴 사람만 고친다. 보낸 값으로 기록 전체를 바꾼다
    @Transactional
    public TriedResponse update(Long userId, Long id, TriedRequest req) {
        Tried tried = own(userId, id);
        validate(userId, req);
        boolean newSuccess = req.success() && !tried.isSuccess();
        tried.update(req.success(), req.toolId(), req.note(), req.imageUrl());
        triedRepository.flush();
        refreshSummary(tried.getRecipePostId(), newSuccess);
        return TriedResponse.from(tried);
    }

    @Transactional
    public void delete(Long userId, Long id) {
        Tried tried = own(userId, id);
        triedRepository.delete(tried);
        triedRepository.flush();
        refreshSummary(tried.getRecipePostId(), false);
    }

    private Tried own(Long userId, Long id) {
        Long postId = triedRepository.findRecipePostId(id).orElseThrow(TriedService::notFound);
        try {
            recipeService.lockForTried(postId);
        } catch (ApiException e) {
            throw notFound();
        }
        Tried tried = triedRepository.findById(id).orElseThrow(TriedService::notFound);
        if (!tried.isWrittenBy(userId)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "NOT_TRIED_AUTHOR", "남긴 사람만 할 수 있습니다");
        }
        return tried;
    }

    private static ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "TRIED_NOT_FOUND", "써봤어요를 찾을 수 없습니다");
    }

    private void validate(Long userId, TriedRequest req) {
        if (req.imageUrl() != null && !fileService.ownsUploadedImage(userId, req.imageUrl())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_IMAGE_URL", "업로드한 이미지만 넣을 수 있습니다");
        }
        Map<String, String> fields = new HashMap<>();
        fields.put("note", req.note());
        SecretScanner.check(fields, Boolean.TRUE.equals(req.confirm()));
        if (req.toolId() != null) {
            taxonomyService.activeTools(List.of(req.toolId()));
        }
    }

    // 기록에서 요약을 다시 세고, 최근 기록이 연달아 실패면 지금은 안 될 수 있음으로 바꾼다
    private void refreshSummary(Long postId, boolean newSuccess) {
        Object[] row = triedRepository.summarize(postId).getFirst();
        recipeService.updateTriedSummary(postId, ((Number) row[0]).intValue(), ((Number) row[1]).intValue(),
                (Instant) row[2], newSuccess);
        int streak = freshness.failStreak();
        List<Boolean> recent = triedRepository.findRecentResults(postId, Limit.of(streak));
        if (!newSuccess && recent.size() == streak && recent.stream().noneMatch(Boolean::booleanValue)) {
            recipeService.markMayNotWork(postId);
        }
    }
}
