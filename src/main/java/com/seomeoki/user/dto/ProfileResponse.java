package com.seomeoki.user.dto;

import com.seomeoki.follow.service.FollowService.FollowStats;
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
        Instant createdAt,
        long followerCount,
        long followingCount,
        boolean following) {

    public static ProfileResponse from(User user, FollowStats stats) {
        List<TaxonomyItem> topics = user.getTopics().stream()
                .sorted(Comparator.comparingInt(t -> t.getSortOrder()))
                .map(TaxonomyItem::from).toList();
        List<TaxonomyItem> tools = user.getTools().stream()
                .sorted(Comparator.comparingInt(t -> t.getSortOrder()))
                .map(TaxonomyItem::from).toList();
        return new ProfileResponse(user.getId(), user.getNickname(), user.getBio(), user.getProfileImageUrl(),
                topics, tools, user.getCreatedAt(), stats.followerCount(), stats.followingCount(), stats.following());
    }
}
