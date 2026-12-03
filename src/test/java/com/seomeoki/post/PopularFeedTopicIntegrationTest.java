package com.seomeoki.post;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.seomeoki.IntegrationTest;
import com.seomeoki.auth.LoginUser;
import com.seomeoki.post.service.PopularityJob;
import com.seomeoki.user.repository.RecommendationRepository;
import com.seomeoki.user.repository.UserRepository;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

// 업무 자동화 주제(id 8, automation)는 이 테스트만 쓴다
class PopularFeedTopicIntegrationTest extends IntegrationTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    UserRepository userRepository;

    @Autowired
    PopularityJob popularityJob;

    @Autowired
    JdbcClient jdbc;

    @Autowired
    RecommendationRepository recommendations;

    @Test
    void popularSortFollowsWeightedRecentReactions() throws Exception {
        Long author = user();
        Long a = user();
        Long b = user();
        Long recipe = create(author, """
                {"type":"RECIPE","title":"인기 레시피","topicId":8,"tools":[{"toolId":1,"modelName":"검증 모델"}],
                 "recipe":{"summary":"s","difficulty":"BEGINNER","prompt":"p","resultText":"r"}}""");
        Long liked = create(author, "{\"type\":\"TIP\",\"title\":\"좋아요만\",\"body\":\"b\",\"topicId\":8}");
        Long quiet = create(author, "{\"type\":\"STORY\",\"title\":\"조용한 글\",\"body\":\"b\",\"topicId\":8}");

        // 레시피: 써봤어요 성공 1(5) = 5, 팁: 좋아요 2(2) + 댓글 1(3) = 5, 점수가 같으면 id가 큰 글이 먼저
        mvc.perform(json(post("/api/v1/posts/" + recipe + "/tried"), a, "{\"success\":true}"));
        mvc.perform(put("/api/v1/posts/" + liked + "/like").with(login(a)).with(csrf()));
        mvc.perform(put("/api/v1/posts/" + liked + "/like").with(login(b)).with(csrf()));
        mvc.perform(json(post("/api/v1/posts/" + liked + "/comments"), b, "{\"body\":\"좋네요\"}"));
        // 7일보다 오래된 반응은 세지 않는다
        mvc.perform(put("/api/v1/posts/" + quiet + "/save").with(login(a)).with(csrf()));
        jdbc.sql("update saves set created_at = now() - interval '8 days' where post_id = ?").param(quiet).update();

        popularityJob.refresh();

        String first = mvc.perform(get("/api/v1/posts").param("sort", "popular").param("topic", "automation")
                        .param("size", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].id").value(liked))
                .andExpect(jsonPath("$.nextCursor").value("5_" + liked))
                .andReturn().getResponse().getContentAsString();
        String cursor = JsonPath.read(first, "$.nextCursor");
        mvc.perform(get("/api/v1/posts").param("sort", "popular").param("topic", "automation")
                        .param("size", "5").param("cursor", cursor))
                .andExpect(jsonPath("$.items[0].id").value(recipe))
                .andExpect(jsonPath("$.items[1].id").value(quiet))
                .andExpect(jsonPath("$.nextCursor").doesNotExist());
        mvc.perform(get("/api/v1/posts").param("sort", "popular").param("cursor", "bad"))
                .andExpect(jsonPath("$.code").value("INVALID_CURSOR"));

        mvc.perform(get("/api/v1/topics/automation"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.topic.slug").value("automation"))
                .andExpect(jsonPath("$.popularRecipes[0].id").value(recipe))
                .andExpect(jsonPath("$.activePeople[0].user.id").value(author))
                .andExpect(jsonPath("$.activePeople[0].postCount").value(3))
                .andExpect(jsonPath("$.wikiDocuments.length()").value(0));
    }

    @Test
    void communityReactionsDoNotAffectPopularityOrPeopleRecommendations() {
        Long serviceAuthor = user();
        Long communityAuthor = user();
        Long reader = user();
        Long service = jdbc.sql("""
                insert into posts (author_id, type, title, body, status)
                values (?, 'STORY', '일반 글', '본문', 'PUBLISHED') returning id
                """).param(serviceAuthor).query(Long.class).single();
        Long community = jdbc.sql("""
                insert into posts (author_id, type, title, body, status, space, board)
                values (?, 'STORY', '게시판 글', '본문', 'PUBLISHED', 'COMMUNITY', 'FREE') returning id
                """).param(communityAuthor).query(Long.class).single();
        jdbc.sql("insert into likes (user_id, post_id) values (?, ?), (?, ?)")
                .params(reader, service, reader, community).update();
        jdbc.sql("insert into saves (user_id, post_id) values (?, ?)").params(reader, community).update();
        jdbc.sql("""
                insert into comments (target_type, target_id, author_id, body, status)
                values ('POST', ?, ?, '댓글', 'PUBLISHED')
                """).params(community, reader).update();

        popularityJob.refresh();
        assertThat(jdbc.sql("select popularity_score from posts where id = ?")
                .param(community).query(Integer.class).single()).isZero();
        assertThat(recommendations.recommend(reader, Integer.MAX_VALUE))
                .containsSubsequence(serviceAuthor, communityAuthor);
    }

    @Test
    void recipeStageFiltersLatestAndPopularPages() throws Exception {
        Long author = user();
        String recipe = """
                {"type":"RECIPE","title":"개발 레시피","topicId":7,"tools":[{"toolId":1,"modelName":"검증 모델"}],
                 "recipe":{"summary":"개발 사례","difficulty":"BEGINNER","prompt":"검증","resultText":"결과","devStage":"%s"}}
                """;
        Long first = create(author, recipe.formatted("DEPLOY"));
        Long second = create(author, recipe.formatted("DEPLOY"));
        create(author, recipe.formatted("PLANNING"));
        for (String sort : List.of("latest", "popular")) {
            String page = mvc.perform(get("/api/v1/posts").param("devStage", "DEPLOY").param("topic", "development")
                            .param("sort", sort).param("size", "1"))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].id").value(second))
                    .andReturn().getResponse().getContentAsString();
            String cursor = JsonPath.read(page, "$.nextCursor");
            mvc.perform(get("/api/v1/posts").param("devStage", "DEPLOY").param("topic", "development")
                            .param("sort", sort).param("size", "1").param("cursor", cursor))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].id").value(first));
        }
        mvc.perform(get("/api/v1/posts").param("devStage", "unknown")).andExpect(status().isBadRequest());
    }

    @Test
    void followingFeedShowsOnlyFollowees() throws Exception {
        Long followee = user();
        Long stranger = user();
        Long reader = user();
        Long followed = create(followee, "{\"type\":\"STORY\",\"title\":\"팔로우한 사람 글\",\"body\":\"b\"}");
        create(stranger, "{\"type\":\"STORY\",\"title\":\"모르는 사람 글\",\"body\":\"b\"}");

        mvc.perform(get("/api/v1/posts").param("feed", "following").with(login(reader)))
                .andExpect(jsonPath("$.items.length()").value(0));
        String nickname = "f" + UUID.randomUUID().toString().substring(0, 8);
        jdbc.sql("update users set nickname = ? where id = ?").params(nickname, followee).update();
        mvc.perform(put("/api/v1/users/" + nickname + "/follow").with(login(reader)).with(csrf()))
                .andExpect(status().is2xxSuccessful());

        mvc.perform(get("/api/v1/posts").param("feed", "following").with(login(reader)))
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].id").value(followed));
        mvc.perform(get("/api/v1/posts").param("feed", "following").param("sort", "popular").with(login(reader)))
                .andExpect(jsonPath("$.items.length()").value(1));
        mvc.perform(get("/api/v1/posts").param("feed", "following"))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/posts").param("feed", "friends")).andExpect(status().isBadRequest());
    }

    @Test
    void topicMustExist() throws Exception {
        Long author = user();
        mvc.perform(json(post("/api/v1/posts"), author, "{\"type\":\"STORY\",\"title\":\"t\",\"body\":\"b\",\"topicId\":999}"))
                .andExpect(jsonPath("$.code").value("TOPIC_NOT_FOUND"));
        mvc.perform(get("/api/v1/posts").param("topic", "nope")).andExpect(jsonPath("$.code").value("TOPIC_NOT_FOUND"));
        mvc.perform(get("/api/v1/topics/nope")).andExpect(status().isNotFound());
    }

    private Long user() {
        return userRepository.save(onboardedMember()).getId();
    }

    private Long create(Long userId, String body) throws Exception {
        String res = mvc.perform(json(post("/api/v1/posts"), userId, body))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(res, "$.id")).longValue();
    }

    private MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder req, Long userId, String body) {
        return req.with(login(userId)).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body);
    }

    private RequestPostProcessor login(Long id) {
        return authentication(new UsernamePasswordAuthenticationToken(new LoginUser(id), null, List.of()));
    }
}
