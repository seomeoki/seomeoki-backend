package com.seomeoki.recipe;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.seomeoki.IntegrationTest;
import com.seomeoki.auth.LoginUser;
import com.seomeoki.recipe.service.RecipeFreshnessJob;
import com.seomeoki.recipe.service.RecipeFreshnessJob.StaleRecipe;
import com.seomeoki.user.entity.User;
import com.seomeoki.user.repository.UserRepository;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

class RecipeFreshnessIntegrationTest extends IntegrationTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    UserRepository userRepository;

    @Autowired
    RecipeFreshnessJob job;

    @Autowired
    JdbcClient jdbc;

    Long author;
    Long user;
    Long recipe;

    @BeforeEach
    void setUp() throws Exception {
        author = userRepository.save(User.newMember()).getId();
        user = userRepository.save(User.newMember()).getId();
        recipe = id(mvc.perform(json(post("/api/v1/posts"), author, """
                {"type":"RECIPE","title":"레시피","topicId":5,"tools":[{"toolId":1,"modelName":"검증 모델"}],
                 "recipe":{"summary":"s","difficulty":"BEGINNER","prompt":"p","resultText":"r"}}
                """)).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
    }

    @Test
    void oldRecipeNeedsRecheckOnceUntilVerified() throws Exception {
        assertThat(job.markStale()).extracting(StaleRecipe::postId).doesNotContain(recipe);
        age(91);
        assertThat(job.markStale()).contains(new StaleRecipe(recipe, author));
        assertThat(job.markStale()).extracting(StaleRecipe::postId).doesNotContain(recipe);
        expectStale("NEEDS_RECHECK");

        mvc.perform(post("/api/v1/posts/" + recipe + "/verify").with(login(author)).with(csrf()))
                .andExpect(status().isOk());
        expectStale("NORMAL");
        assertThat(job.markStale()).extracting(StaleRecipe::postId).doesNotContain(recipe);

        age(89);
        assertThat(job.markStale()).extracting(StaleRecipe::postId).doesNotContain(recipe);
    }

    @Test
    void consecutiveFailuresMarkMayNotWorkUntilSomeoneSucceeds() throws Exception {
        tried(user, false);
        tried(user, false);
        expectStale("NORMAL");
        tried(userRepository.save(User.newMember()).getId(), false);
        expectStale("MAY_NOT_WORK");

        // 오래된 레시피라도 더 나쁜 표시를 덮어쓰지 않는다
        age(120);
        assertThat(job.markStale()).extracting(StaleRecipe::postId).doesNotContain(recipe);
        expectStale("MAY_NOT_WORK");

        tried(user, true);
        expectStale("NORMAL");
        tried(user, false);
        expectStale("NORMAL");
    }

    private void age(int days) {
        jdbc.sql("update recipe_details set verified_at = now() - make_interval(days => ?) where post_id = ?")
                .params(days, recipe).update();
    }

    private void tried(Long userId, boolean success) throws Exception {
        mvc.perform(json(post("/api/v1/posts/" + recipe + "/tried"), userId, "{\"success\":" + success + "}"))
                .andExpect(status().isCreated());
    }

    private void expectStale(String expected) throws Exception {
        mvc.perform(get("/api/v1/posts/" + recipe)).andExpect(jsonPath("$.recipe.staleStatus").value(expected));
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
