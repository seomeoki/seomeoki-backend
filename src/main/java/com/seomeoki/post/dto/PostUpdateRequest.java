package com.seomeoki.post.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.seomeoki.recipe.dto.RecipeRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class PostUpdateRequest {
    @Size(max = 100)
    private String title;
    @Size(min = 1, max = 20000) @Pattern(regexp = "(?s).*\\S.*")
    private String body;
    private Integer questionAttemptsOffset;
    private Long topicId;
    @Size(max = 5)
    private List<@NotNull @Valid PostToolRequest> tools;
    @Size(max = 5)
    private List<@Pattern(regexp = ".*\\S.*") @Size(max = 30) String> tags;
    @Size(max = 10)
    private List<@Size(max = 500) @Pattern(regexp = "https?://.+") String> imageUrls;
    private Long usedRecipeId;
    @Valid
    private RecipeRequest recipe;
    private Boolean confirm;

    @JsonIgnore @Setter(AccessLevel.NONE)
    private boolean titleProvided;
    @JsonIgnore @Setter(AccessLevel.NONE)
    private boolean topicIdProvided;
    @JsonIgnore @Setter(AccessLevel.NONE)
    private boolean usedRecipeIdProvided;

    public void setTitle(String title) {
        this.title = title;
        titleProvided = true;
    }

    public void setTopicId(Long topicId) {
        this.topicId = topicId;
        topicIdProvided = true;
    }

    public void setUsedRecipeId(Long usedRecipeId) {
        this.usedRecipeId = usedRecipeId;
        usedRecipeIdProvided = true;
    }
}
