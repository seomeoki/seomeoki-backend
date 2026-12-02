package com.seomeoki.reaction;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.seomeoki.IntegrationTest;
import com.seomeoki.auth.LoginUser;
import com.seomeoki.post.service.PostService;
import com.seomeoki.user.entity.User;
import com.seomeoki.user.repository.UserRepository;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

class ReactionIntegrationTest extends IntegrationTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    UserRepository userRepository;

    @Autowired
    PostService postService;

    Long author;
    Long reader;

    @BeforeEach
    void setUp() {
        author = userRepository.save(User.newMember()).getId();
        reader = userRepository.save(User.newMember()).getId();
    }

    @Test
    void likeIsCountedOnceAndShownToViewer() throws Exception {
        Long id = newPost("좋아요 받을 글");
        for (int i = 0; i < 2; i++) {
            mvc.perform(put("/api/v1/posts/" + id + "/like").with(login(reader)).with(csrf()))
                    .andExpect(status().isNoContent());
        }
        mvc.perform(put("/api/v1/posts/" + id + "/like").with(login(author)).with(csrf()));
        mvc.perform(get("/api/v1/posts/" + id).with(login(reader)))
                .andExpect(jsonPath("$.likeCount").value(2))
                .andExpect(jsonPath("$.viewer.liked").value(true))
                .andExpect(jsonPath("$.viewer.saved").value(false));
        mvc.perform(get("/api/v1/posts/" + id)).andExpect(jsonPath("$.viewer").doesNotExist());

        for (int i = 0; i < 2; i++) {
            mvc.perform(delete("/api/v1/posts/" + id + "/like").with(login(reader)).with(csrf()))
                    .andExpect(status().isNoContent());
        }
        mvc.perform(get("/api/v1/posts/" + id).with(login(reader)))
                .andExpect(jsonPath("$.likeCount").value(1))
                .andExpect(jsonPath("$.viewer.liked").value(false));
    }

    @Test
    void reactionsNeedLoginAndPublishedPost() throws Exception {
        Long id = newPost("숨길 글");
        mvc.perform(put("/api/v1/posts/" + id + "/like").with(csrf())).andExpect(status().isUnauthorized());
        postService.hide(id);
        mvc.perform(put("/api/v1/posts/" + id + "/like").with(login(reader)).with(csrf()))
                .andExpect(status().isNotFound());
        mvc.perform(put("/api/v1/posts/" + id + "/save").with(login(reader)).with(csrf()))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/users/me/saves")).andExpect(status().isUnauthorized());
    }

    @Test
    void mySavesArePrivateAndPaged() throws Exception {
        Long a = newPost("a");
        Long b = newPost("b");
        Long c = newPost("c");
        Long hidden = newPost(reader, "숨긴 글");
        Long deleted = newPost(reader, "삭제한 글");
        for (Long id : List.of(a, b, c, hidden, deleted)) {
            mvc.perform(put("/api/v1/posts/" + id + "/save").with(login(reader)).with(csrf()))
                    .andExpect(status().isNoContent());
        }
        postService.hide(b);
        postService.hide(hidden);
        postService.delete(reader, deleted);

        String first = mvc.perform(get("/api/v1/users/me/saves").param("size", "1").with(login(reader)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].id").value(c))
                .andReturn().getResponse().getContentAsString();
        String cursor = JsonPath.read(first, "$.nextCursor");
        mvc.perform(get("/api/v1/users/me/saves").param("size", "1").param("cursor", cursor).with(login(reader)))
                .andExpect(jsonPath("$.items[0].id").value(a))
                .andExpect(jsonPath("$.nextCursor").doesNotExist());
        mvc.perform(get("/api/v1/users/me/saves").param("size", "2").with(login(reader)))
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.items[0].id").value(c))
                .andExpect(jsonPath("$.items[1].id").value(a))
                .andExpect(jsonPath("$.nextCursor").doesNotExist());
        mvc.perform(get("/api/v1/users/me/saves").with(login(author)))
                .andExpect(jsonPath("$.items.length()").value(0));

        mvc.perform(delete("/api/v1/posts/" + a + "/save").with(login(reader)).with(csrf()));
        mvc.perform(get("/api/v1/posts/" + a)).andExpect(jsonPath("$.saveCount").value(0));
        mvc.perform(get("/api/v1/posts/" + c)).andExpect(jsonPath("$.saveCount").value(1));
    }

    private Long newPost(String title) throws Exception {
        return newPost(author, title);
    }

    private Long newPost(Long authorId, String title) throws Exception {
        String res = mvc.perform(post("/api/v1/posts").with(login(authorId)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":\"STORY\",\"title\":\"" + title + "\",\"body\":\"b\"}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(res, "$.id")).longValue();
    }

    private RequestPostProcessor login(Long id) {
        return authentication(new UsernamePasswordAuthenticationToken(new LoginUser(id), null, List.of()));
    }
}
