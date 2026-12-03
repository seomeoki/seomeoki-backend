package com.seomeoki.post.dto;

import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.seomeoki.common.ApiException;
import com.seomeoki.recipe.dto.RecipeRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.Setter;
import org.springframework.http.HttpStatus;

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

    @JsonIgnore @Setter(AccessLevel.NONE)
    private boolean serviceFieldProvided;
    @JsonIgnore @Setter(AccessLevel.NONE)
    private boolean nullContentProvided;

    public void validateCommunityFields() {
        if (serviceFieldProvided || nullContentProvided || (titleProvided && (title == null || title.isBlank()))) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_INPUT",
                    "커뮤니티 글은 제목과 본문, 이미지만 수정할 수 있습니다");
        }
    }

    @JsonAnySetter
    public void ignoreUnknownField(String name, Object value) {
        serviceFieldProvided = true;
    }

    public void setBody(String body) {
        this.body = body;
        nullContentProvided |= body == null;
    }

    public void setImageUrls(List<String> imageUrls) {
        this.imageUrls = imageUrls;
        nullContentProvided |= imageUrls == null;
    }

    public void setTitle(String title) {
        this.title = title;
        titleProvided = true;
    }

    public void setQuestionAttemptsOffset(Integer questionAttemptsOffset) {
        this.questionAttemptsOffset = questionAttemptsOffset;
        serviceFieldProvided = true;
    }

    public void setTools(List<PostToolRequest> tools) {
        this.tools = tools;
        serviceFieldProvided = true;
    }

    public void setTags(List<String> tags) {
        this.tags = tags;
        serviceFieldProvided = true;
    }

    public void setRecipe(RecipeRequest recipe) {
        this.recipe = recipe;
        serviceFieldProvided = true;
    }

    public void setConfirm(Boolean confirm) {
        this.confirm = confirm;
        serviceFieldProvided = true;
    }

    public void setTopicId(Long topicId) {
        this.topicId = topicId;
        topicIdProvided = true;
        serviceFieldProvided = true;
    }

    public void setUsedRecipeId(Long usedRecipeId) {
        this.usedRecipeId = usedRecipeId;
        usedRecipeIdProvided = true;
        serviceFieldProvided = true;
    }
}
