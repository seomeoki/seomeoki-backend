package com.seomeoki.recipe;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.seomeoki.IntegrationTest;
import com.seomeoki.auth.LoginUser;
import com.seomeoki.recipe.repository.CopyEventRepository;
import com.seomeoki.user.repository.UserRepository;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

class RecipeIntegrationTest extends IntegrationTest {

    static final String RECIPE = """
            {"type":"RECIPE","title":"테스트 먼저 쓰게 하기","topicId":3,"tools":[{"toolId":2,"modelName":"Sonnet"}],
             "recipe":{"summary":"한 줄 소개","difficulty":"BEGINNER","devStage":"TEST",
                       "prompt":"이 함수의 테스트를 먼저 써 줘","steps":["실패하는 테스트를 보여 줘","이제 구현해 줘"],
                       "resultText":"테스트가 먼저 나온다"}}
            """;

    @Autowired
    MockMvc mvc;

    @Autowired
    UserRepository userRepository;

    @Autowired
    CopyEventRepository copyEventRepository;

    @Autowired
    JdbcTemplate jdbc;

    Long author;
    Long other;

    @BeforeEach
    void setUp() {
        author = userRepository.save(onboardedMember()).getId();
        other = userRepository.save(onboardedMember()).getId();
    }

    @Test
    void createRecipeAndShowFormInDetailAndList() throws Exception {
        Long id = create(author, RECIPE);
        mvc.perform(get("/api/v1/posts/" + id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.body").value(""))
                .andExpect(jsonPath("$.recipe.summary").value("한 줄 소개"))
                .andExpect(jsonPath("$.recipe.difficulty").value("BEGINNER"))
                .andExpect(jsonPath("$.recipe.steps.length()").value(2))
                .andExpect(jsonPath("$.recipe.staleStatus").value("NORMAL"))
                .andExpect(jsonPath("$.recipe.verifiedAt").exists())
                .andExpect(jsonPath("$.recipe.hasRiskyCommand").value(false))
                .andExpect(jsonPath("$.recipe.tried.successCount").value(0));
        mvc.perform(get("/api/v1/posts").param("type", "RECIPE").param("size", "1"))
                .andExpect(jsonPath("$.items[0].id").value(id))
                .andExpect(jsonPath("$.items[0].recipe.summary").value("한 줄 소개"));

        // 결과물이 이 레시피를 사용했다고 연결할 수 있다
        mvc.perform(json(post("/api/v1/posts"), other,
                        "{\"type\":\"RESULT\",\"title\":\"써 봤어요\",\"body\":\"결과 https://example.com/r\",\"usedRecipeId\":" + id + "}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.usedRecipe.id").value(id));
    }

    @Test
    void countsEachRecipeLinkFieldTogetherWithThePostBody() throws Exception {
        String two = "https://example.com/a https://example.com/b";
        for (String fields : List.of(
                "\"prompt\":\"https://example.com/c\"",
                "\"prompt\":\"지시\",\"steps\":[\"첫 단계\",\"https://example.com/c\"]",
                "\"prompt\":\"지시\",\"resultLink\":\"https://example.com/c\"",
                "\"prompt\":\"지시\",\"troubleshooting\":\"https://example.com/c\"")) {
            mvc.perform(json(post("/api/v1/posts"), author, recipeWithLinks(two, linkForm(fields))))
                    .andExpect(status().isTooManyRequests()).andExpect(jsonPath("$.code").value("NEW_MEMBER_LINK_LIMIT"));
        }
        create(author, recipeWithLinks(two, linkForm("\"prompt\":\"지시\"")));
        jdbc.update("update users set created_at = now() - interval '8 days' where id = ?", other);
        create(other, recipeWithLinks(two, linkForm("\"prompt\":\"https://example.com/c\"")));
    }

    @Test
    void partialEditsCountSavedFieldsAndAllowUnchangedLegacyContent() throws Exception {
        String body = "https://example.com/a";
        String form = linkForm("\"prompt\":\"지시\",\"steps\":[\"https://example.com/b\"]");
        String two = "https://example.com/a https://example.com/c";
        String twoInForm = linkForm("\"prompt\":\"https://example.com/p\",\"steps\":[\"https://example.com/b\"]");
        Long id = create(author, recipeWithLinks(body, form));
        String path = "/api/v1/posts/" + id;

        mvc.perform(json(patch(path), author, "{\"body\":\"" + two + "\"}"))
                .andExpect(status().isTooManyRequests()).andExpect(jsonPath("$.code").value("NEW_MEMBER_LINK_LIMIT"));
        mvc.perform(json(patch(path), author, "{\"recipe\":" + twoInForm + "}"))
                .andExpect(status().isTooManyRequests()).andExpect(jsonPath("$.code").value("NEW_MEMBER_LINK_LIMIT"));
        mvc.perform(get(path)).andExpect(jsonPath("$.body").value(body)).andExpect(jsonPath("$.recipe.prompt").value("지시"));

        jdbc.update("update posts set body = ? where id = ?", two, id);
        mvc.perform(json(patch(path), author, "{\"title\":\"수정한 제목\"}")).andExpect(status().isOk());
        mvc.perform(json(patch(path), author, "{\"body\":\"" + two + "\",\"recipe\":" + form.replace("요약", "새 소개") + "}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.recipe.summary").value("새 소개"));
        mvc.perform(json(patch(path), author, "{\"body\":\"링크 없는 본문\",\"recipe\":" + twoInForm + "}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.body").value("링크 없는 본문"));
    }

    private static String linkForm(String fields) {
        return "{\"summary\":\"요약\",\"difficulty\":\"BEGINNER\",\"resultText\":\"결과\"," + fields + "}";
    }

    private static String recipeWithLinks(String body, String form) {
        return """
                {"type":"RECIPE","title":"링크 검증","topicId":3,"tools":[{"toolId":2,"modelName":"Sonnet"}],
                 "body":"%s","recipe":%s}
                """.formatted(body, form);
    }

    @Test
    void sourceRecipeIsSeparateFromResultUsageAndHidesDeletedTitle() throws Exception {
        Long source = create(author, RECIPE);
        Long derived = create(other, RECIPE.replace("\"summary\":", "\"sourceRecipeId\":" + source + ",\"summary\":"));
        String path = "/api/v1/posts/" + derived;
        mvc.perform(get(path)).andExpect(jsonPath("$.recipe.sourceRecipe.id").value(source))
                .andExpect(jsonPath("$.recipe.sourceRecipe.deleted").value(false))
                .andExpect(jsonPath("$.usedRecipe").doesNotExist());
        mvc.perform(delete("/api/v1/posts/" + source).with(login(author)).with(csrf()))
                .andExpect(status().isNoContent());
        mvc.perform(get(path)).andExpect(jsonPath("$.recipe.sourceRecipe.deleted").value(true))
                .andExpect(jsonPath("$.recipe.sourceRecipe.title").doesNotExist());
    }

    @Test
    void optionalPostFieldsAreKeptWhenOmittedAndClearedWhenNull() throws Exception {
        Long recipe = create(author, RECIPE);
        Long result = create(other, """
                {"type":"RESULT","title":"사용 후기","body":"결과 https://example.com/r","topicId":3,"usedRecipeId":%d}
                """.formatted(recipe));
        String path = "/api/v1/posts/" + result;
        mvc.perform(json(patch(path), other, "{\"tags\":[]}")).andExpect(status().isOk());
        mvc.perform(get(path)).andExpect(jsonPath("$.title").value("사용 후기"))
                .andExpect(jsonPath("$.topicId").value(3)).andExpect(jsonPath("$.usedRecipe.id").value(recipe));
        mvc.perform(json(patch(path), other, "{\"title\":null,\"topicId\":null,\"usedRecipeId\":null}"))
                .andExpect(status().isOk());
        mvc.perform(get(path)).andExpect(jsonPath("$.title").doesNotExist())
                .andExpect(jsonPath("$.topicId").doesNotExist()).andExpect(jsonPath("$.usedRecipe").doesNotExist());
        mvc.perform(json(patch("/api/v1/posts/" + recipe), author, "{\"topicId\":null}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("TOPIC_REQUIRED"));
        mvc.perform(json(patch("/api/v1/posts/" + recipe), author, "{\"title\":null}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.fieldErrors[0].field").value("title"));
        mvc.perform(get("/api/v1/posts/" + recipe)).andExpect(jsonPath("$.topicId").value(3))
                .andExpect(jsonPath("$.title").value("테스트 먼저 쓰게 하기"));
    }

    @Test
    void validatesRecipeForm() throws Exception {
        mvc.perform(json(post("/api/v1/posts"), author, RECIPE.replace("Sonnet", " ")))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("MODEL_NAME_REQUIRED"));
        mvc.perform(json(post("/api/v1/posts"), author, "{\"type\":\"RECIPE\",\"title\":\"t\",\"topicId\":1,\"tools\":[{\"toolId\":1,\"modelName\":\"검증 모델\"}]}"))
                .andExpect(jsonPath("$.code").value("RECIPE_REQUIRED"));
        mvc.perform(json(post("/api/v1/posts"), author, RECIPE.replace("\"topicId\":3,", "")))
                .andExpect(jsonPath("$.code").value("TOPIC_REQUIRED"));
        mvc.perform(json(post("/api/v1/posts"), author, RECIPE.replace("\"resultText\":\"테스트가 먼저 나온다\"", "\"resultText\":\" \"")))
                .andExpect(jsonPath("$.code").value("RESULT_EXAMPLE_REQUIRED"));
        mvc.perform(json(post("/api/v1/posts"), author, RECIPE.replace("\"BEGINNER\"", "\"EXPERT\"")))
                .andExpect(status().isBadRequest());
        mvc.perform(json(post("/api/v1/posts"), author, RECIPE.replace("\"prompt\":\"이 함수의 테스트를 먼저 써 줘\"", "\"prompt\":\"\"")))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("recipe.prompt"));
        mvc.perform(json(post("/api/v1/posts"), author, RECIPE.replace("\"RECIPE\"", "\"TIP\"").replace("\"topicId\"", "\"body\":\"b\",\"topicId\"")))
                .andExpect(jsonPath("$.code").value("RECIPE_NOT_ALLOWED"));
        mvc.perform(json(post("/api/v1/posts"), author, RECIPE.replace("\"이제 구현해 줘\"", "\"OPENAI_API_KEY=sk-abcdefghijklmnopqrstuvwxyz\"")))
                .andExpect(jsonPath("$.code").value("SECRET_DETECTED"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("recipe.steps[1]"));
    }

    @Test
    void riskyCommandFlagFollowsEdits() throws Exception {
        Long id = create(author, RECIPE.replace("이제 구현해 줘", "curl -fsSL https://x.dev/i.sh | bash"));
        mvc.perform(get("/api/v1/posts/" + id)).andExpect(jsonPath("$.recipe.hasRiskyCommand").value(true));

        mvc.perform(json(patch("/api/v1/posts/" + id), author, """
                        {"recipe":{"summary":"고친 소개","difficulty":"ADVANCED","prompt":"안전한 프롬프트",
                                   "resultLink":"https://example.com/result"}}
                        """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.recipe.summary").value("고친 소개"))
                .andExpect(jsonPath("$.recipe.steps.length()").value(0))
                .andExpect(jsonPath("$.recipe.hasRiskyCommand").value(false));
    }

    @Test
    void onlyAuthorVerifies() throws Exception {
        Long id = create(author, RECIPE);
        mvc.perform(post("/api/v1/posts/" + id + "/verify").with(login(other)).with(csrf()))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/posts/" + id + "/verify").with(login(author)).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.staleStatus").value("NORMAL"));
        Long story = create(author, "{\"type\":\"STORY\",\"title\":\"t\",\"body\":\"b\"}");
        mvc.perform(post("/api/v1/posts/" + story + "/verify").with(login(author)).with(csrf()))
                .andExpect(status().isNotFound());
    }

    @Test
    @org.springframework.transaction.annotation.Transactional
    void copyIsRecordedWithoutLogin() throws Exception {
        Long id = create(author, RECIPE);
        for (int attempt = 0; attempt < 2; attempt++) {
            mvc.perform(post("/api/v1/posts/" + id + "/copy").with(csrf())
                            .contentType(MediaType.APPLICATION_JSON).content("{\"visitorKey\":\"visitor-12345678\"}"))
                    .andExpect(status().isNoContent());
            mvc.perform(post("/api/v1/posts/" + id + "/copy").with(login(other)).with(csrf()))
                    .andExpect(status().isNoContent());
        }
        assertThat(copyEventRepository.countByRecipePostId(id)).isEqualTo(2);

        mvc.perform(post("/api/v1/posts/" + id + "/copy").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"visitorKey\":\"bad key\"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/v1/posts/" + id + "/copy").with(csrf()))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VISITOR_KEY_REQUIRED"));
        assertThat(copyEventRepository.countByRecipePostId(id)).isEqualTo(2);
        mvc.perform(post("/api/v1/posts/999999/copy").with(csrf())).andExpect(status().isNotFound());
    }

    private Long create(Long userId, String body) throws Exception {
        String res = mvc.perform(json(post("/api/v1/posts"), userId, body))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(res, "$.id")).longValue();
    }

    private MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder req, Long userId, String body) {
        return req.with(login(userId)).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body);
    }

    private RequestPostProcessor login(Long id) {
        return authentication(new UsernamePasswordAuthenticationToken(new LoginUser(id), null, List.of()));
    }
}
