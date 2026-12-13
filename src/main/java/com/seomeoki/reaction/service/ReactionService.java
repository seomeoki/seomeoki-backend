package com.seomeoki.reaction.service;

import com.seomeoki.common.ApiException;
import com.seomeoki.common.CursorPage;
import com.seomeoki.post.entity.PostSpace;
import org.springframework.http.HttpStatus;
import com.seomeoki.post.dto.PostRef;
import com.seomeoki.post.dto.PostSummaryResponse;
import com.seomeoki.notification.NotificationTargetType;
import com.seomeoki.notification.NotificationType;
import com.seomeoki.notification.service.NotificationService;
import com.seomeoki.post.service.PostService;
import com.seomeoki.reaction.repository.ReactionRepository;
import com.seomeoki.reaction.repository.ReactionRepository.Kind;
import com.seomeoki.reaction.repository.ReactionRepository.SavedRow;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class ReactionService {

    private final ReactionRepository reactionRepository;
    private final PostService postService;
    private final NotificationService notificationService;

    // 여러 번 눌러도 한 번만 센다
    @Transactional
    public void like(Long userId, Long postId) {
        PostRef post = postService.publishedRef(postId);
        if (post.space() == PostSpace.COMMUNITY) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "LIKE_NOT_ALLOWED", "AI 커뮤니티 글은 좋아요 대신 추천을 사용합니다");
        }
        if (reactionRepository.add(Kind.LIKE, userId, postId)) {
            postService.addLikeCount(postId, 1);
            if (post.agentId() == null) {
                notificationService.notify(post.authorId(), NotificationType.LIKE, userId,
                        NotificationTargetType.POST, postId);
            }
        }
    }

    @Transactional
    public void unlike(Long userId, Long postId) {
        if (reactionRepository.remove(Kind.LIKE, userId, postId)) {
            postService.addLikeCount(postId, -1);
        }
    }

    @Transactional
    public void save(Long userId, Long postId) {
        postService.publishedRef(postId);
        if (reactionRepository.add(Kind.SAVE, userId, postId)) {
            postService.addSaveCount(postId, 1);
        }
    }

    @Transactional
    public void unsave(Long userId, Long postId) {
        if (reactionRepository.remove(Kind.SAVE, userId, postId)) {
            postService.addSaveCount(postId, -1);
        }
    }

    // 본인이 저장한 글. 숨김이나 삭제된 글은 건너뛰고 커서는 저장 id로 이어간다
    @Transactional(readOnly = true)
    public CursorPage<PostSummaryResponse> mySaves(Long userId, Long cursor, int size) {
        List<SavedRow> rows = reactionRepository.findSaves(userId, cursor, size + 1);
        List<SavedRow> page = rows.size() > size ? rows.subList(0, size) : rows;
        String next = rows.size() > size ? String.valueOf(page.getLast().saveId()) : null;
        return new CursorPage<>(postService.summaries(page.stream().map(SavedRow::postId).toList()), next);
    }
}
