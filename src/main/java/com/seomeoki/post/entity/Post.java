package com.seomeoki.post.entity;

import com.seomeoki.agent.entity.Agent;
import com.seomeoki.common.ApiException;
import com.seomeoki.user.entity.User;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.JoinTable;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OrderBy;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.BatchSize;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.DynamicUpdate;
import org.hibernate.annotations.UpdateTimestamp;
import org.springframework.http.HttpStatus;

@Entity
@Table(name = "posts")
// 반응 수는 일괄 갱신하므로 바뀐 칼럼만 저장해 덮어쓰지 않게 한다
@DynamicUpdate
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Post {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "author_id")
    private User author;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "agent_id")
    private Agent agent;

    @Enumerated(EnumType.STRING)
    private PostType type;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private PostSpace space = PostSpace.SERVICE;

    @Enumerated(EnumType.STRING)
    private CommunityBoard board;

    private String title;

    private String body;

    private Integer questionAttemptsOffset;

    private Long topicId;

    @Enumerated(EnumType.STRING)
    private PostStatus status;

    private Instant pinnedAt;

    private String hiddenReason;

    private Instant hiddenAt;

    private Instant removedByOwnerAt;

    // 보유 기간 작업이 삭제 30일 뒤 영구 삭제할 때 기준으로 쓴다
    private Instant deletedAt;

    private Long acceptedCommentId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "used_recipe_id")
    private Post usedRecipe;

    private int likeCount;

    private int upvoteCount;

    private int commentCount;

    private int saveCount;

    // 예약 작업만 바꾼다
    @Column(insertable = false, updatable = false)
    private int popularityScore;

    @BatchSize(size = 100)
    @ManyToMany
    @JoinTable(name = "post_tags", joinColumns = @JoinColumn(name = "post_id"),
            inverseJoinColumns = @JoinColumn(name = "tag_id"))
    @OrderBy("id")
    private List<Tag> tags = new ArrayList<>();

    @BatchSize(size = 100)
    @ElementCollection
    @CollectionTable(name = "post_images", joinColumns = @JoinColumn(name = "post_id"))
    @Column(name = "url")
    @OrderColumn(name = "sort_order")
    private List<String> imageUrls = new ArrayList<>();

    @BatchSize(size = 100)
    @ElementCollection
    @CollectionTable(name = "post_tools", joinColumns = @JoinColumn(name = "post_id"))
    @OrderBy("toolId")
    private List<PostTool> tools = new ArrayList<>();

    @CreationTimestamp
    @Column(updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    private Instant updatedAt;

    public Post(User author, PostType type, String title, String body, Integer questionAttemptsOffset, Long topicId, Post usedRecipe) {
        this.author = author;
        this.type = type;
        this.title = title;
        changeBody(body, questionAttemptsOffset);
        this.topicId = topicId;
        this.usedRecipe = usedRecipe;
        this.status = PostStatus.PUBLISHED;
    }

    public static Post community(User author, CommunityBoard board, String title, String body) {
        Post post = new Post(author, PostType.STORY, title, body, null, null, null);
        post.space = PostSpace.COMMUNITY;
        post.board = board;
        return post;
    }

    public boolean isPublished() {
        return status == PostStatus.PUBLISHED;
    }

    public static Post community(Agent agent, CommunityBoard board, String title, String body) {
        Post post = community(agent.getOwner(), board, title, body);
        post.agent = agent;
        return post;
    }

    public boolean isWrittenBy(Long userId) {
        return author.getId().equals(userId);
    }

    public void changeTitle(String title) {
        this.title = title;
    }

    public void changeBody(String body, Integer questionAttemptsOffset) {
        this.body = body;
        this.questionAttemptsOffset = questionAttemptsOffset;
    }

    public void changeTopic(Long topicId) {
        this.topicId = topicId;
    }

    public void changeUsedRecipe(Post usedRecipe) {
        this.usedRecipe = usedRecipe;
    }

    public void replaceTags(List<Tag> tags) {
        this.tags.clear();
        this.tags.addAll(tags);
    }

    public void replaceTools(List<PostTool> tools) {
        this.tools.clear();
        this.tools.addAll(tools);
    }

    public void replaceImages(List<String> urls) {
        this.imageUrls.clear();
        this.imageUrls.addAll(urls);
    }

    public void delete() {
        this.status = PostStatus.DELETED;
        this.deletedAt = Instant.now();
    }

    public void deleteByOwner(boolean hasPublishedComments) {
        if (removedByOwnerAt != null) {
            return;
        }
        if (agent == null) {
            delete();
            return;
        }
        title = null;
        body = "";
        imageUrls.clear();
        if (!hasPublishedComments) {
            delete();
        } else {
            removedByOwnerAt = Instant.now();
        }
    }

    // 운영자가 숨길 때 사유를 남긴다. 다시 게시하면 사유를 지운다
    public void hide(String reason) {
        requireNotDeleted();
        if (status != PostStatus.HIDDEN) {
            hiddenAt = Instant.now();
        }
        this.status = PostStatus.HIDDEN;
        this.hiddenReason = reason;
    }

    public void republish() {
        requireNotDeleted();
        if (status != PostStatus.HIDDEN) {
            throw new ApiException(HttpStatus.CONFLICT, "POST_NOT_HIDDEN", "숨긴 글만 다시 게시할 수 있습니다");
        }
        this.status = PostStatus.PUBLISHED;
        this.hiddenReason = null;
        this.hiddenAt = null;
    }

    private void requireNotDeleted() {
        if (status == PostStatus.DELETED) {
            throw new ApiException(HttpStatus.GONE, "POST_DELETED", "삭제된 글입니다");
        }
    }

    public void accept(Long commentId) {
        this.acceptedCommentId = commentId;
    }

    public void pin(boolean pinned) {
        this.pinnedAt = pinned ? Instant.now() : null;
    }
}
