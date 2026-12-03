package com.seomeoki.post.service;

import com.seomeoki.common.ApiException;
import com.seomeoki.post.dto.AuthorResponse;
import com.seomeoki.post.dto.PostListQuery;
import com.seomeoki.post.dto.TopicSpaceResponse;
import com.seomeoki.post.dto.TopicSpaceResponse.ActivePerson;
import com.seomeoki.post.entity.PostType;
import com.seomeoki.taxonomy.dto.TaxonomyItem;
import com.seomeoki.taxonomy.service.TaxonomyService;
import com.seomeoki.user.entity.User;
import com.seomeoki.user.repository.UserRepository;
import com.seomeoki.wiki.service.WikiService;
import java.util.List;
import java.util.Map;
import java.util.LinkedHashMap;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class TopicSpaceService {

    private static final int SIZE = 5;

    private final TaxonomyService taxonomyService;
    private final PostService postService;
    private final UserRepository userRepository;
    private final JdbcClient jdbc;
    private final WikiService wikiService;

    @Transactional(readOnly = true)
    public TopicSpaceResponse get(String slug) {
        TaxonomyItem topic = taxonomyService.topics().stream().filter(t -> t.slug().equals(slug)).findFirst()
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "TOPIC_NOT_FOUND", "주제를 찾을 수 없습니다"));
        var recipes = postService.list(null,
                new PostListQuery("all", "popular", PostType.RECIPE, slug, null, null, false, null, SIZE)).items();
        var questions = postService.list(null,
                new PostListQuery("all", "latest", PostType.QUESTION, slug, null, null, true, null, SIZE)).items();
        return new TopicSpaceResponse(topic, recipes, activePeople(topic.id()), questions,
                wikiService.recentByTopic(topic.id(), SIZE));
    }

    // 최근 30일 이 주제에 글을 많이 쓴 사람
    private List<ActivePerson> activePeople(Long topicId) {
        Map<Long, Integer> counts = jdbc.sql("""
                        select p.author_id, count(*) as cnt from posts p join users u on u.id = p.author_id
                        where p.topic_id = ? and p.status = 'PUBLISHED' and u.status <> 'WITHDRAWN'
                          and p.created_at >= now() - interval '30 days'
                        group by p.author_id order by cnt desc, max(p.id) desc limit ?
                        """)
                .params(topicId, SIZE)
                .query((rs, i) -> Map.entry(rs.getLong("author_id"), rs.getInt("cnt"))).list().stream()
                .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue, (a, b) -> a,
                        LinkedHashMap::new));
        Map<Long, User> users = userRepository.findAllById(counts.keySet()).stream()
                .collect(Collectors.toMap(User::getId, Function.identity()));
        return counts.entrySet().stream()
                .map(e -> new ActivePerson(AuthorResponse.from(users.get(e.getKey())), e.getValue()))
                .toList();
    }
}
