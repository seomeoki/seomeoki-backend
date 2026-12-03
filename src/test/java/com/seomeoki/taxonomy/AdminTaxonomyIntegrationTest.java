package com.seomeoki.taxonomy;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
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
import com.seomeoki.common.ApiException;
import com.seomeoki.taxonomy.service.TaxonomyService;
import com.seomeoki.user.entity.User;
import com.seomeoki.user.entity.UserRole;
import com.seomeoki.user.repository.UserRepository;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

class AdminTaxonomyIntegrationTest extends IntegrationTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    UserRepository userRepository;

    @Autowired
    TaxonomyService taxonomyService;

    @Test
    void adminCreatesUpdatesAndDeactivatesTool() throws Exception {
        Long admin = user(UserRole.ADMIN);
        String body = send(post("/api/v1/admin/tools"), admin,
                "{\"slug\":\"windsurf\",\"name\":\" Windsurf \",\"sortOrder\":50}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("Windsurf"))
                .andExpect(jsonPath("$.active").value(true))
                .andReturn().getResponse().getContentAsString();
        Integer id = JsonPath.read(body, "$.id");

        mvc.perform(get("/api/v1/tools")).andExpect(jsonPath("$[?(@.slug == 'windsurf')]").isNotEmpty());

        send(post("/api/v1/admin/tools"), admin, "{\"slug\":\"windsurf\",\"name\":\"중복\"}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SLUG_TAKEN"));

        send(patch("/api/v1/admin/tools/" + id), admin, "{\"name\":\"Windsurf IDE\",\"active\":false}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Windsurf IDE"))
                .andExpect(jsonPath("$.sortOrder").value(50))
                .andExpect(jsonPath("$.active").value(false));

        mvc.perform(get("/api/v1/tools")).andExpect(jsonPath("$[?(@.slug == 'windsurf')]").isEmpty());
        mvc.perform(get("/api/v1/admin/tools").with(login(admin)))
                .andExpect(jsonPath("$[?(@.slug == 'windsurf')].active").value(false));
        assertThatThrownBy(() -> taxonomyService.activeTools(List.of(id.longValue())))
                .isInstanceOf(ApiException.class);
    }

    @Test
    void membersCanRequestToolsAndAdminsCanPageThroughThem() throws Exception {
        Long member = user(UserRole.MEMBER);
        Long admin = user(UserRole.ADMIN);
        String path = "/api/v1/tool-requests";
        String list = "/api/v1/admin/tool-requests";
        send(post(path), member, "{\"name\":\"  \"}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("name"));
        send(post(path), member, "{\"name\":\"" + "가".repeat(51) + "\"}").andExpect(status().isBadRequest());
        send(post(path), member, "{\"name\":\"첫 요청\"}").andExpect(status().isCreated());
        String result = send(post(path), member, "{\"name\":\" 둘째 요청 \"}")
                .andExpect(status().isCreated()).andExpect(jsonPath("$.name").value("둘째 요청"))
                .andExpect(jsonPath("$.createdAt").isString()).andReturn().getResponse().getContentAsString();
        Integer latest = JsonPath.read(result, "$.id");
        mvc.perform(get(list).with(login(member))).andExpect(status().isForbidden());
        mvc.perform(get(list).with(login(admin)).param("size", "1"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].id").value(latest))
                .andExpect(jsonPath("$.nextCursor").value(latest.toString()));
        mvc.perform(get(list).with(login(admin)).param("size", "1").param("cursor", latest.toString()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].name").value("첫 요청"));
        mvc.perform(post(path).with(csrf()).contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"새 도구\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void adminCreatesInactiveTopicSafely() throws Exception {
        Long admin = user(UserRole.ADMIN);
        String body = send(post("/api/v1/admin/topics"), admin, "{\"slug\":\"test-topic\",\"name\":\"테스트\"}")
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        Integer id = JsonPath.read(body, "$.id");
        // 다른 테스트의 공개 목록에 영향을 주지 않도록 바로 비활성화한다
        send(patch("/api/v1/admin/topics/" + id), admin, "{\"active\":false}").andExpect(status().isOk());
        send(patch("/api/v1/admin/topics/999999"), admin, "{\"active\":false}")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("TOPIC_NOT_FOUND"));
    }

    @Test
    void invalidInputAndNonAdminAreRejected() throws Exception {
        Long admin = user(UserRole.ADMIN);
        send(post("/api/v1/admin/topics"), admin, "{\"slug\":\"Bad Slug\",\"name\":\"x\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("slug"));
        send(patch("/api/v1/admin/topics/1"), admin, "{\"name\":\"   \"}")
                .andExpect(status().isBadRequest());

        Long member = user(UserRole.MEMBER);
        send(post("/api/v1/admin/topics"), member, "{\"slug\":\"nope\",\"name\":\"x\"}")
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/admin/topics").with(login(member))).andExpect(status().isForbidden());
    }

    private ResultActions send(org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder req,
            Long userId, String json) throws Exception {
        return mvc.perform(req.with(login(userId)).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private Long user(UserRole role) {
        User user = onboardedMember();
        user.changeRole(role);
        return userRepository.save(user).getId();
    }

    private static RequestPostProcessor login(Long id) {
        return authentication(new UsernamePasswordAuthenticationToken(new LoginUser(id), null, List.of()));
    }
}
