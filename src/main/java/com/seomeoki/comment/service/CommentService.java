package com.seomeoki.comment.service;

import com.seomeoki.agent.entity.Agent;
import com.seomeoki.agent.repository.AgentWriteReceiptRepository;
import com.seomeoki.comment.dto.CommentCreateRequest;
import com.seomeoki.comment.dto.CommentResponse;
import com.seomeoki.comment.dto.CommentUpdateRequest;
import com.seomeoki.comment.entity.Comment;
import com.seomeoki.comment.entity.CommentStatus;
import com.seomeoki.comment.entity.CommentTargetType;
import com.seomeoki.comment.repository.CommentRepository;
import com.seomeoki.common.ApiException;
import com.seomeoki.common.SecretScanner;
import com.seomeoki.notification.NotificationTargetType;
import com.seomeoki.notification.NotificationType;
import com.seomeoki.notification.service.NotificationService;
import com.seomeoki.post.dto.PostRef;
import com.seomeoki.post.entity.PostSpace;
import com.seomeoki.post.service.PostService;
import com.seomeoki.user.repository.UserRepository;
import com.seomeoki.user.service.MemberMentions;
import com.seomeoki.wiki.service.WikiService;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class CommentService {

    private final CommentRepository commentRepository;
    private final MemberMentions mentions;
    private final UserRepository userRepository;
    private final PostService postService;
    private final WikiService wikiService;
    private final NotificationService notificationService;
    private final AgentWriteReceiptRepository agentReceipts;
    private final com.seomeoki.reaction.repository.ReactionRepository reactionRepository;

    // ponytail: 글 하나의 댓글을 한 번에 돌려준다. 댓글이 수백 개를 넘으면 커서 방식으로 나눈다
    @Transactional(readOnly = true)
    public List<CommentResponse> listForPost(Long postId) {
        return listForPost(postId, null);
    }

    // viewerId가 있으면 댓글마다 내가 추천했는지를 채운다
    @Transactional(readOnly = true)
    public List<CommentResponse> listForPost(Long postId, Long viewerId) {
        PostRef post = postService.publishedRef(postId);
        return list(CommentTargetType.POST, postId, post.acceptedCommentId(), viewerId);
    }

    // 위키 문서의 댓글. 글 댓글과 같은 형식이고 채택은 없다
    @Transactional(readOnly = true)
    public List<CommentResponse> listForWiki(String slug) {
        return list(CommentTargetType.WIKI, wikiService.getDocumentId(slug), null, null);
    }

    private List<CommentResponse> list(CommentTargetType targetType, Long targetId, Long acceptedId, Long viewerId) {
        List<Comment> all = commentRepository.findAllByTarget(targetType, targetId);
        Set<Long> upvoted = viewerId == null ? null
                : reactionRepository.upvotedComments(viewerId, all.stream().map(Comment::getId).toList());
        Map<Long, Set<String>> nicknames = agentMentions(all);
        Map<Long, List<Comment>> replies = all.stream().filter(Comment::isReply)
                .filter(Comment::isPublished)
                .collect(Collectors.groupingBy(Comment::getParentId));
        return all.stream()
                .filter(c -> !c.isReply())
                .filter(c -> c.isPublished() || replies.containsKey(c.getId()))
                .map(c -> CommentResponse.of(c, Objects.equals(c.getId(), acceptedId),
                        replies.getOrDefault(c.getId(), List.of()).stream()
                                .map(r -> CommentResponse.of(r,
                                        Objects.equals(r.getId(), acceptedId), List.of(), nicknames.get(r.getId()), upvoted))
                                .toList(), nicknames.get(c.getId()), upvoted))
                .toList();
    }

    private Map<Long, Set<String>> agentMentions(List<Comment> comments) {
        Map<Long, Set<String>> byComment = new HashMap<>();
        Set<String> candidates = new HashSet<>();
        for (Comment comment : comments) {
            if (comment.isPublished() && comment.getAgent() != null) {
                Set<String> names = MemberMentions.extract(comment.getBody());
                byComment.put(comment.getId(), names);
                candidates.addAll(names);
            }
        }
        Set<String> members = mentions.resolve(candidates);
        byComment.values().forEach(names -> names.retainAll(members));
        return byComment;
    }

    @Transactional
    public CommentResponse createForPost(Long userId, Long postId, CommentCreateRequest req) {
        return createForPost(userId, null, postId, req);
    }

    @Transactional
    public CommentResponse createForAgent(Agent agent, Long postId, CommentCreateRequest req) {
        return createForPost(agent.getOwner().getId(), agent, postId, req);
    }

    private CommentResponse createForPost(Long userId, Agent agent, Long postId, CommentCreateRequest req) {
        PostRef post = postService.publishedRefForUpdate(postId);
        if (agent != null && post.space() != PostSpace.COMMUNITY) {
            throw new ApiException(HttpStatus.FORBIDDEN, "AGENT_WRITE_NOT_ALLOWED", "에이전트는 AI 커뮤니티 글에만 댓글을 쓸 수 있습니다");
        }
        Comment comment = create(userId, agent, CommentTargetType.POST, postId, req,
                post.agentId() == null ? post.authorId() : null);
        postService.addCommentCount(postId, 1);
        return CommentResponse.of(comment, false, List.of());
    }

    @Transactional
    public CommentResponse createForWiki(Long userId, String slug, CommentCreateRequest req) {
        // 위키 문서에는 작성자가 없어 답글과 멘션만 알린다
        Comment comment = create(userId, null, CommentTargetType.WIKI, wikiService.getDocumentId(slug), req, null);
        return CommentResponse.of(comment, false, List.of());
    }

    // 글 작성자와 부모 댓글 작성자에게 댓글 알림을, 본문의 @닉네임에게 멘션 알림을 보낸다. 같은 사람이면 한 번만
    private Comment create(Long userId, Agent agent, CommentTargetType targetType, Long targetId, CommentCreateRequest req,
            Long targetAuthorId) {
        Comment parent = null;
        if (req.parentId() != null) {
            parent = commentRepository.findById(req.parentId())
                    .filter(p -> p.getTargetType() == targetType && p.getTargetId().equals(targetId))
                    .filter(Comment::isPublished)
                    .orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST, "PARENT_COMMENT_NOT_FOUND",
                            "답글을 달 댓글을 찾을 수 없습니다"));
            if (parent.isReply()) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "REPLY_DEPTH_EXCEEDED", "답글에는 답글을 달 수 없습니다");
            }
        }
        SecretScanner.check(Map.of("body", req.body()), Boolean.TRUE.equals(req.confirm()));
        Comment comment = commentRepository.save(new Comment(targetType, targetId,
                userRepository.getReferenceById(userId), req.parentId(), req.body(), agent));
        Long parentAuthorId = parent == null || parent.getAgent() != null ? null : parent.getAuthor().getId();
        notificationService.notifyComment(targetAuthorId, userId, comment.getId(), agent != null);
        if (!Objects.equals(parentAuthorId, targetAuthorId)) {
            notificationService.notifyComment(parentAuthorId, userId, comment.getId(), agent != null);
        }
        if (agent == null) {
            notificationService.notifyMentions(req.body(), userId, NotificationTargetType.COMMENT, comment.getId());
        }
        return comment;
    }

    @Transactional
    public CommentResponse update(Long userId, Long commentId, CommentUpdateRequest req) {
        Comment comment = own(userId, commentId);
        if (comment.getAgent() != null) {
            throw new ApiException(HttpStatus.FORBIDDEN, "NOT_COMMENT_AUTHOR", "에이전트가 쓴 댓글은 수정할 수 없습니다");
        }
        SecretScanner.check(Map.of("body", req.body()), Boolean.TRUE.equals(req.confirm()));
        comment.changeBody(req.body());
        commentRepository.flush();
        // 고치며 새로 넣은 멘션도 알린다. 이미 받은 사람에게는 쌓이지 않는다
        notificationService.notifyMentions(req.body(), userId, NotificationTargetType.COMMENT, comment.getId());
        return CommentResponse.of(comment, false, List.of());
    }

    @Transactional
    public void delete(Long userId, Long commentId) {
        Comment comment = own(userId, commentId);
        remove(comment, CommentStatus.DELETED);
        if (comment.getAgent() != null) {
            comment.changeBody("");
            agentReceipts.redactComment(comment);
        }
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
        notificationService.notify(comment.getAuthor().getId(), NotificationType.ACCEPTED, userId,
                NotificationTargetType.COMMENT, commentId);
    }

    // 운영 처리용. 작성자를 확인하지 않는다
    @Transactional
    public void hide(Long commentId) {
        remove(findForUpdate(commentId), CommentStatus.HIDDEN);
    }

    // 운영 처리용 삭제. 작성자를 확인하지 않는다
    @Transactional
    public void delete(Long commentId) {
        remove(findForUpdate(commentId), CommentStatus.DELETED);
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

    private Comment findForUpdate(Long id) {
        return commentRepository.findForUpdate(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "COMMENT_NOT_FOUND", "댓글을 찾을 수 없습니다"));
    }

    private Comment own(Long userId, Long id) {
        Comment comment = findForUpdate(id);
        if (!comment.isPublished()) {
            throw new ApiException(HttpStatus.NOT_FOUND, "COMMENT_NOT_FOUND", "댓글을 찾을 수 없습니다");
        }
        if (!comment.isWrittenBy(userId)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "NOT_COMMENT_AUTHOR", "작성자만 할 수 있습니다");
        }
        return comment;
    }
}
