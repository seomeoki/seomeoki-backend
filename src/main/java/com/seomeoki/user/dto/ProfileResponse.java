package com.seomeoki.user.dto;

import com.seomeoki.taxonomy.dto.TaxonomyItem;
import com.seomeoki.user.entity.User;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;

public record ProfileResponse(
        Long id,
        String nickname,
        String bio,
        String profileImageUrl,
        List<TaxonomyItem> topics,
        List<TaxonomyItem> tools,
        Instant createdAt) {

    public static ProfileResponse from(User user) {
        List<TaxonomyItem> topics = user.getTopics().stream()
                .sorted(Comparator.comparingInt(t -> t.getSortOrder()))
                .map(TaxonomyItem::from).toList();
        List<TaxonomyItem> tools = user.getTools().stream()
                .sorted(Comparator.comparingInt(t -> t.getSortOrder()))
                .map(TaxonomyItem::from).toList();
        return new ProfileResponse(user.getId(), user.getNickname(), user.getBio(), user.getProfileImageUrl(),
                topics, tools, user.getCreatedAt());
    }
}
