package com.seomeoki.comment.service;

import com.seomeoki.comment.dto.CommentCreateRequest;
import com.seomeoki.comment.dto.CommentResponse;
import com.seomeoki.comment.dto.CommentUpdateRequest;
import com.seomeoki.comment.entity.Comment;
import com.seomeoki.comment.entity.CommentStatus;
import com.seomeoki.comment.entity.CommentTargetType;
import com.seomeoki.comment.repository.CommentRepository;
import com.seomeoki.common.ApiException;
import com.seomeoki.common.SecretScanner;
import com.seomeoki.post.dto.PostRef;
import com.seomeoki.post.service.PostService;
import com.seomeoki.user.repository.UserRepository;
import com.seomeoki.wiki.service.WikiService;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class CommentService {

    private final CommentRepository commentRepository;
    private final UserRepository userRepository;
    private final PostService postService;
    private final WikiService wikiService;

    // ponytail: 글 하나의 댓글을 한 번에 돌려준다. 댓글이 수백 개를 넘으면 커서 방식으로 나눈다
    @Transactional(readOnly = true)
    public List<CommentResponse> listForPost(Long postId) {
        PostRef post = postService.publishedRef(postId);
        return list(CommentTargetType.POST, postId, post.acceptedCommentId());
    }

    // 위키 문서의 댓글. 글 댓글과 같은 형식이고 채택은 없다
    @Transactional(readOnly = true)
    public List<CommentResponse> listForWiki(String slug) {
        return list(CommentTargetType.WIKI, wikiService.getDocumentId(slug), null);
    }

    private List<CommentResponse> list(CommentTargetType targetType, Long targetId, Long acceptedId) {
        List<Comment> all = commentRepository.findAllByTarget(targetType, targetId);
        Map<Long, List<Comment>> replies = all.stream().filter(Comment::isReply)
                .filter(Comment::isPublished)
                .collect(Collectors.groupingBy(Comment::getParentId));
        return all.stream()
                .filter(c -> !c.isReply())
                .filter(c -> c.isPublished() || replies.containsKey(c.getId()))
                .map(c -> CommentResponse.of(c, Objects.equals(c.getId(), acceptedId),
                        replies.getOrDefault(c.getId(), List.of()).stream()
                                .map(r -> CommentResponse.of(r,
                                        Objects.equals(r.getId(), acceptedId), List.of()))
                                .toList()))
                .toList();
    }

    @Transactional
    public CommentResponse createForPost(Long userId, Long postId, CommentCreateRequest req) {
        postService.publishedRef(postId);
        Comment comment = create(userId, CommentTargetType.POST, postId, req);
        postService.addCommentCount(postId, 1);
        return CommentResponse.of(comment, false, List.of());
    }

    @Transactional
    public CommentResponse createForWiki(Long userId, String slug, CommentCreateRequest req) {
        Comment comment = create(userId, CommentTargetType.WIKI, wikiService.getDocumentId(slug), req);
        return CommentResponse.of(comment, false, List.of());
    }

    private Comment create(Long userId, CommentTargetType targetType, Long targetId, CommentCreateRequest req) {
        if (req.parentId() != null) {
            Comment parent = commentRepository.findById(req.parentId())
                    .filter(p -> p.getTargetType() == targetType && p.getTargetId().equals(targetId))
                    .filter(Comment::isPublished)
                    .orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST, "PARENT_COMMENT_NOT_FOUND",
                            "답글을 달 댓글을 찾을 수 없습니다"));
            if (parent.isReply()) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "REPLY_DEPTH_EXCEEDED", "답글에는 답글을 달 수 없습니다");
            }
        }
        SecretScanner.check(Map.of("body", req.body()), Boolean.TRUE.equals(req.confirm()));
        return commentRepository.save(new Comment(targetType, targetId,
                userRepository.getReferenceById(userId), req.parentId(), req.body()));
    }

    @Transactional
    public CommentResponse update(Long userId, Long commentId, CommentUpdateRequest req) {
        Comment comment = own(userId, commentId);
        SecretScanner.check(Map.of("body", req.body()), Boolean.TRUE.equals(req.confirm()));
        comment.changeBody(req.body());
        commentRepository.flush();
        return CommentResponse.of(comment, false, List.of());
    }

    @Transactional
    public void delete(Long userId, Long commentId) {
        remove(own(userId, commentId), CommentStatus.DELETED);
    }

    // 질문 작성자가 자기 글의 다른 사람 댓글을 채택한다
    @Transactional
    public void accept(Long userId, Long postId, Long commentId) {
        if (!postService.publishedRef(postId).authorId().equals(userId)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "NOT_POST_AUTHOR", "작성자만 할 수 있습니다");
        }
        Comment comment = commentRepository.findById(commentId)
                .filter(c -> c.getTargetType() == CommentTargetType.POST && c.getTargetId().equals(postId))
                .filter(Comment::isPublished)
                .orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST, "COMMENT_NOT_FOUND",
                        "채택할 댓글을 찾을 수 없습니다"));
        if (comment.isWrittenBy(userId)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "CANNOT_ACCEPT_OWN", "자기 댓글은 채택할 수 없습니다");
        }
        postService.accept(userId, postId, commentId);
    }

    // 운영 처리용. 작성자를 확인하지 않는다
    @Transactional
    public void hide(Long commentId) {
        remove(find(commentId), CommentStatus.HIDDEN);
    }

    @Transactional(readOnly = true)
    public Optional<Long> findAuthorId(Long commentId) {
        return commentRepository.findAuthorId(commentId);
    }

    private void remove(Comment comment, CommentStatus status) {
        if (comment.isPublished() && comment.getTargetType() == CommentTargetType.POST) {
            postService.addCommentCount(comment.getTargetId(), -1);
            postService.clearAccepted(comment.getTargetId(), comment.getId());
        }
        comment.changeStatus(status);
    }

    private Comment find(Long id) {
        return commentRepository.findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "COMMENT_NOT_FOUND", "댓글을 찾을 수 없습니다"));
    }

    private Comment own(Long userId, Long id) {
        Comment comment = find(id);
        if (!comment.isPublished()) {
            throw new ApiException(HttpStatus.NOT_FOUND, "COMMENT_NOT_FOUND", "댓글을 찾을 수 없습니다");
        }
        if (!comment.isWrittenBy(userId)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "NOT_COMMENT_AUTHOR", "작성자만 할 수 있습니다");
        }
        return comment;
    }
}
