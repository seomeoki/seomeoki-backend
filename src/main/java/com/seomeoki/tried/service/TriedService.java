package com.seomeoki.tried.service;

import com.seomeoki.common.ApiException;
import com.seomeoki.common.CursorPage;
import com.seomeoki.common.SecretScanner;
import com.seomeoki.file.service.FileService;
import com.seomeoki.recipe.config.RecipeFreshnessProperties;
import com.seomeoki.recipe.service.RecipeService;
import com.seomeoki.taxonomy.service.TaxonomyService;
import com.seomeoki.tried.dto.TriedRequest;
import com.seomeoki.tried.dto.TriedResponse;
import com.seomeoki.tried.dto.UserTriedResponse;
import com.seomeoki.tried.entity.Tried;
import com.seomeoki.tried.repository.TriedRepository;
import com.seomeoki.user.repository.UserRepository;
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
        if (req.imageUrl() != null && !fileService.isStoredImage(req.imageUrl())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_IMAGE_URL", "업로드한 이미지만 넣을 수 있습니다");
        }
        Map<String, String> fields = new HashMap<>();
        fields.put("note", req.note());
        SecretScanner.check(fields, Boolean.TRUE.equals(req.confirm()));
        if (req.toolId() != null) {
            taxonomyService.activeTools(List.of(req.toolId()));
        }
        recipeService.recordTried(postId, userId, req.success());
        Tried tried = triedRepository.save(new Tried(postId, userRepository.getReferenceById(userId), req.success(),
                req.toolId(), req.note(), req.imageUrl()));
        if (!req.success()) {
            int streak = freshness.failStreak();
            List<Boolean> recent = triedRepository.findRecentResults(postId, Limit.of(streak));
            if (recent.size() == streak && recent.stream().noneMatch(Boolean::booleanValue)) {
                recipeService.markMayNotWork(postId);
            }
        }
        return TriedResponse.from(tried);
    }
}
