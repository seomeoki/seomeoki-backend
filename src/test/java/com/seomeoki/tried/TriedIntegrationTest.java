package com.seomeoki.tried;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.seomeoki.IntegrationTest;
import com.seomeoki.auth.LoginUser;
import com.seomeoki.tried.dto.TriedRequest;
import com.seomeoki.tried.dto.TriedResponse;
import com.seomeoki.tried.service.TriedService;
import com.seomeoki.user.repository.UserRepository;
import jakarta.persistence.EntityManager;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.support.TransactionTemplate;

class TriedIntegrationTest extends IntegrationTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    UserRepository userRepository;

    @Autowired
    JdbcClient jdbc;

    @Autowired
    TriedService triedService;

    @Autowired
    TransactionTemplate transactions;

    @Autowired
    EntityManager entityManager;

    Long author;
    Long user;
    Long recipe;

    @BeforeEach
    void setUp() throws Exception {
        author = userRepository.save(onboardedMember()).getId();
        user = userRepository.save(onboardedMember()).getId();
        recipe = id(mvc.perform(json(post("/api/v1/posts"), author, """
                {"type":"RECIPE","title":"레시피","topicId":1,"tools":[{"toolId":1,"modelName":"검증 모델"}],
                 "recipe":{"summary":"s","difficulty":"BEGINNER","prompt":"p","resultText":"r"}}
                """)).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
    }

    @Test
    void triedUpdatesRecipeSummary() throws Exception {
        // 확인 날짜를 과거로 돌려 다른 사람의 성공이 갱신하는지 본다
        jdbc.sql("update recipe_details set verified_at = now() - interval '100 days', stale_status = 'NEEDS_RECHECK' where post_id = ?")
                .param(recipe).update();

        mvc.perform(json(post("/api/v1/posts/" + recipe + "/tried"), user, "{\"success\":false,\"note\":\"안 됐어요\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.author.id").value(user));
        mvc.perform(json(post("/api/v1/posts/" + recipe + "/tried"), author, "{\"success\":true}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("CANNOT_TRY_OWN"));
        mvc.perform(get("/api/v1/posts/" + recipe))
                .andExpect(jsonPath("$.recipe.tried.successCount").value(0))
                .andExpect(jsonPath("$.recipe.tried.failCount").value(1))
                .andExpect(jsonPath("$.recipe.staleStatus").value("NEEDS_RECHECK"));

        mvc.perform(json(post("/api/v1/posts/" + recipe + "/tried"), user, "{\"success\":true}"))
                .andExpect(status().isCreated());
        mvc.perform(get("/api/v1/posts/" + recipe))
                .andExpect(jsonPath("$.recipe.tried.successCount").value(1))
                .andExpect(jsonPath("$.recipe.staleStatus").value("NORMAL"));
        mvc.perform(get("/api/v1/posts").param("type", "RECIPE"))
                .andExpect(jsonPath("$.items[?(@.id == " + recipe + ")].recipe.triedSuccessCount").value(1));

        mvc.perform(get("/api/v1/posts/" + recipe + "/tried").param("size", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.items[0].success").value(true))
                .andExpect(jsonPath("$.nextCursor").doesNotExist());
    }

    @Test
    void concurrentChangesKeepSummaryInSyncWithEntries() throws Exception {
        TriedRequest success = new TriedRequest(true, null, null, null, null);
        TriedRequest failure = new TriedRequest(false, null, null, null, null);
        together(() -> triedService.create(user, recipe, success), () -> triedService.create(user, recipe, failure),
                () -> triedService.create(user, recipe, success), () -> triedService.create(user, recipe, failure));
        List<TriedResponse> entries = assertSummary(2, 2);

        Long toUpdate = entries.stream().filter(t -> !t.success()).findFirst().orElseThrow().id();
        Long toDelete = entries.stream().filter(TriedResponse::success).findFirst().orElseThrow().id();
        together(() -> triedService.create(user, recipe, success), () -> triedService.update(user, toUpdate, success),
                () -> triedService.delete(user, toDelete));
        assertSummary(3, 1);
    }

    @Test
    void waitingWriterIncludesTheFirstMembersCommittedResult() throws Exception {
        Long other = userRepository.save(onboardedMember()).getId();
        TriedRequest success = new TriedRequest(true, null, null, null, null);
        TriedRequest failure = new TriedRequest(false, null, null, null, null);
        try (var pool = Executors.newSingleThreadExecutor()) {
            var waiting = transactions.execute(status -> {
                triedService.create(user, recipe, success);
                entityManager.flush();
                int firstPid = jdbc.sql("select pg_backend_pid()").query(Integer.class).single();
                var pending = pool.submit(() -> triedService.create(other, recipe, failure));
                // 두 번째 회원의 쓰기가 실제로 대기 중일 때 첫 트랜잭션을 끝낸다
                await().atMost(10, TimeUnit.SECONDS).until(() -> jdbc.sql(
                        "select exists (select 1 from pg_stat_activity where ? = any(pg_blocking_pids(pid)))")
                        .param(firstPid).query(Boolean.class).single());
                return pending;
            });
            waiting.get(10, TimeUnit.SECONDS);
        }
        assertSummary(1, 1);
    }

    private List<TriedResponse> assertSummary(int successes, int failures) throws Exception {
        List<TriedResponse> entries = triedService.list(recipe, null, 20).items();
        assertThat(entries).hasSize(successes + failures);
        assertThat(entries.stream().filter(TriedResponse::success).count()).isEqualTo(successes);
        mvc.perform(get("/api/v1/posts/" + recipe))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.recipe.tried.successCount").value(successes))
                .andExpect(jsonPath("$.recipe.tried.failCount").value(failures));
        assertThat(jdbc.sql("""
                select r.last_success_at is not distinct from (select max(t.created_at) from tried t
                    where t.recipe_post_id = r.post_id and t.success)
                from recipe_details r where r.post_id = ?
                """).param(recipe).query(Boolean.class).single()).isTrue();
        return entries;
    }

    private static void together(Runnable... changes) throws Exception {
        CyclicBarrier start = new CyclicBarrier(changes.length);
        try (var pool = Executors.newFixedThreadPool(changes.length)) {
            List<Future<?>> results = new ArrayList<>();
            for (Runnable change : changes) {
                results.add(pool.submit(() -> {
                    start.await(10, TimeUnit.SECONDS);
                    change.run();
                    return null;
                }));
            }
            for (Future<?> result : results) {
                result.get(30, TimeUnit.SECONDS);
            }
        }
    }

    @Test
    void triedIsOnlyForPublishedRecipes() throws Exception {
        Long story = id(mvc.perform(json(post("/api/v1/posts"), author,
                "{\"type\":\"STORY\",\"title\":\"t\",\"body\":\"b\"}")).andReturn().getResponse().getContentAsString());
        mvc.perform(json(post("/api/v1/posts/" + story + "/tried"), user, "{\"success\":true}"))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/posts/" + story + "/tried")).andExpect(status().isNotFound());
        mvc.perform(json(post("/api/v1/posts/" + recipe + "/tried"), user, "{}"))
                .andExpect(status().isBadRequest());
        mvc.perform(json(post("/api/v1/posts/" + recipe + "/tried"), user,
                        "{\"success\":true,\"imageUrl\":\"https://evil.example/a.png\"}"))
                .andExpect(jsonPath("$.code").value("INVALID_IMAGE_URL"));
        mvc.perform(json(post("/api/v1/posts/" + recipe + "/tried"), user,
                        "{\"success\":true,\"note\":\"AKIAABCDEFGHIJKLMNOP\"}"))
                .andExpect(jsonPath("$.code").value("SECRET_DETECTED"));
        mvc.perform(post("/api/v1/posts/" + recipe + "/tried").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"success\":true}"))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/posts/" + recipe)).andExpect(jsonPath("$.recipe.tried.successCount").value(0));
    }

    private static Long id(String json) {
        return ((Number) JsonPath.read(json, "$.id")).longValue();
    }

    private MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder req, Long userId, String body) {
        return req.with(login(userId)).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body);
    }

    private RequestPostProcessor login(Long id) {
        return authentication(new UsernamePasswordAuthenticationToken(new LoginUser(id), null, List.of()));
    }
}
