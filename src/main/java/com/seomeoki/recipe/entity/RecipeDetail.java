package com.seomeoki.recipe.entity;

import com.seomeoki.post.entity.Post;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.MapsId;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "recipe_details")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class RecipeDetail {

    @Id
    private Long postId;

    @MapsId
    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "post_id")
    private Post post;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "source_recipe_id")
    private Post sourceRecipe;

    public void changeSourceRecipe(Post sourceRecipe) {
        this.sourceRecipe = sourceRecipe;
    }

    private String summary;

    @Enumerated(EnumType.STRING)
    private Difficulty difficulty;

    @Enumerated(EnumType.STRING)
    private DevStage devStage;

    private String prerequisites;

    private String prompt;

    // 여러 번 주고받는 레시피의 단계별 프롬프트
    @JdbcTypeCode(SqlTypes.JSON)
    private List<String> steps = new ArrayList<>();

    private String resultText;

    private String resultLink;

    private String troubleshooting;

    private Instant verifiedAt;

    @Enumerated(EnumType.STRING)
    private StaleStatus staleStatus;

    private int triedSuccessCount;

    private int triedFailCount;

    private Instant lastSuccessAt;

    private boolean hasRiskyCommand;

    @CreationTimestamp
    @Column(updatable = false)
    private Instant createdAt;

    public RecipeDetail(Post post) {
        this.post = post;
        this.verifiedAt = Instant.now();
        this.staleStatus = StaleStatus.NORMAL;
    }

    public void fill(String summary, Difficulty difficulty, DevStage devStage, String prerequisites, String prompt,
            List<String> steps, String resultText, String resultLink, String troubleshooting) {
        this.summary = summary;
        this.difficulty = difficulty;
        this.devStage = devStage;
        this.prerequisites = prerequisites;
        this.prompt = prompt;
        this.steps = new ArrayList<>(steps);
        this.resultText = resultText;
        this.resultLink = resultLink;
        this.troubleshooting = troubleshooting;
        this.hasRiskyCommand = RiskyCommandDetector.detect(prompt, steps);
    }

    // 써봤어요가 바뀔 때마다 기록에서 다시 센 수로 맞춘다
    public void replaceTriedSummary(int successCount, int failCount, Instant lastSuccessAt) {
        this.triedSuccessCount = successCount;
        this.triedFailCount = failCount;
        this.lastSuccessAt = lastSuccessAt;
    }

    public void markMayNotWork() {
        this.staleStatus = StaleStatus.MAY_NOT_WORK;
    }

    // 작성자가 다시 확인했거나 다른 사람이 성공했을 때
    public void markVerified() {
        this.verifiedAt = Instant.now();
        this.staleStatus = StaleStatus.NORMAL;
    }
}
