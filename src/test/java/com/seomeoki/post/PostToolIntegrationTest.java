package com.seomeoki.post;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.seomeoki.IntegrationTest;
import com.seomeoki.auth.LoginUser;
import com.seomeoki.user.entity.User;
import com.seomeoki.user.repository.UserRepository;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

// Gemini 도구(id 6, gemini)는 이 테스트만 쓴다
class PostToolIntegrationTest extends IntegrationTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    UserRepository userRepository;

    @Test
    void postsKeepToolsAndCanBeFilteredByToolSlug() throws Exception {
        Long author = userRepository.save(User.newMember()).getId();
        Long withGemini = create(author, """
                {"type":"TIP","title":"제미나이 팁","body":"b",
                 "tools":[{"toolId":6,"modelName":" 2.5 Pro "},{"toolId":6,"modelName":"중복"},{"toolId":1}]}""");
        Long without = create(author, "{\"type\":\"TIP\",\"title\":\"도구 없는 팁\",\"body\":\"b\"}");

        mvc.perform(get("/api/v1/posts/" + withGemini))
                .andExpect(jsonPath("$.tools.length()").value(2))
                .andExpect(jsonPath("$.tools[0].slug").value("claude"))
                .andExpect(jsonPath("$.tools[1].slug").value("gemini"))
                .andExpect(jsonPath("$.tools[1].name").value("Gemini"))
                .andExpect(jsonPath("$.tools[1].modelName").value("2.5 Pro"));
        mvc.perform(get("/api/v1/posts").param("tool", "gemini"))
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].id").value(withGemini))
                .andExpect(jsonPath("$.items[0].tools.length()").value(2));
        mvc.perform(get("/api/v1/posts").param("tool", "nope")).andExpect(jsonPath("$.code").value("TOOL_NOT_FOUND"));

        mvc.perform(json(patch("/api/v1/posts/" + without), author, "{\"tools\":[{\"toolId\":6}]}"))
                .andExpect(jsonPath("$.tools[0].slug").value("gemini"));
        mvc.perform(json(patch("/api/v1/posts/" + withGemini), author, "{\"tools\":[]}"))
                .andExpect(jsonPath("$.tools.length()").value(0));
        mvc.perform(get("/api/v1/posts").param("tool", "gemini"))
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].id").value(without));
    }

    @Test
    void toolsAreValidatedAndRequiredForRecipes() throws Exception {
        Long author = userRepository.save(User.newMember()).getId();
        mvc.perform(json(post("/api/v1/posts"), author,
                        "{\"type\":\"TIP\",\"title\":\"t\",\"body\":\"b\",\"tools\":[{\"toolId\":999}]}"))
                .andExpect(jsonPath("$.code").value("TOOL_NOT_FOUND"));
        String recipe = """
                {"type":"RECIPE","title":"r","topicId":2,%s
                 "recipe":{"summary":"s","difficulty":"BEGINNER","prompt":"p","resultText":"r"}}""";
        mvc.perform(json(post("/api/v1/posts"), author, recipe.formatted("")))
                .andExpect(jsonPath("$.code").value("TOOL_REQUIRED"));
        Long id = create(author, recipe.formatted("\"tools\":[{\"toolId\":3,\"modelName\":\"GPT-5\"}],"));
        mvc.perform(json(patch("/api/v1/posts/" + id), author, "{\"tools\":[]}"))
                .andExpect(jsonPath("$.code").value("TOOL_REQUIRED"));

        Long tester = userRepository.save(User.newMember()).getId();
        mvc.perform(json(post("/api/v1/posts/" + id + "/tried"), tester, "{\"success\":true,\"toolId\":999}"))
                .andExpect(jsonPath("$.code").value("TOOL_NOT_FOUND"));
        mvc.perform(json(post("/api/v1/posts/" + id + "/tried"), tester, "{\"success\":true,\"toolId\":3}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.toolId").value(3));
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
