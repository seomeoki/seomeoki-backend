package com.seomeoki.tried.dto;

import com.seomeoki.post.dto.AuthorResponse;
import com.seomeoki.tried.entity.Tried;
import java.time.Instant;

public record TriedResponse(Long id, AuthorResponse author, boolean success, Long toolId, String note,
        String imageUrl, Instant createdAt) {

    public static TriedResponse from(Tried t) {
        return new TriedResponse(t.getId(), AuthorResponse.from(t.getUser()), t.isSuccess(), t.getToolId(),
                t.getNote(), t.getImageUrl(), t.getCreatedAt());
    }
}
