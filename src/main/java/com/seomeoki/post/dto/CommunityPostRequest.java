package com.seomeoki.post.dto;

import com.seomeoki.post.entity.CommunityBoard;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;

public record CommunityPostRequest(
        @NotNull CommunityBoard board,
        @NotBlank @Size(max = 100) String title,
        @NotBlank @Size(max = 20000) String body,
        @Size(max = 10) List<@NotBlank @Size(max = 500) @Pattern(regexp = "https?://.+") String> imageUrls,
        Boolean confirm) {
}
