package com.seomeoki.comment;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.seomeoki.IntegrationTest;
import com.seomeoki.auth.LoginUser;
import com.seomeoki.comment.service.CommentService;
import com.seomeoki.user.entity.User;
import com.seomeoki.user.repository.UserRepository;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

class CommentIntegrationTest extends IntegrationTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    UserRepository userRepository;

    @Autowired
    CommentService commentService;

    Long asker;
    Long answerer;
    Long question;

    @BeforeEach
    void setUp() throws Exception {
        asker = userRepository.save(User.newMember()).getId();
        answerer = userRepository.save(User.newMember()).getId();
        question = id(mvc.perform(json(post("/api/v1/posts"), asker,
                "{\"type\":\"QUESTION\",\"title\":\"질문\",\"body\":\"어떻게 하나요\",\"tools\":[{\"toolId\":1}],\"topicId\":1}")).andReturn()
                .getResponse().getContentAsString());
    }

    @Test
    void repliesAreLimitedToOneLevel() throws Exception {
        Long top = comment(answerer, null, "답변");
        Long reply = comment(asker, top, "고마워요");
        mvc.perform(json(post("/api/v1/posts/" + question + "/comments"), answerer,
                        "{\"body\":\"답글의 답글\",\"parentId\":" + reply + "}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("REPLY_DEPTH_EXCEEDED"));

        mvc.perform(get("/api/v1/posts/" + question + "/comments"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].body").value("답변"))
                .andExpect(jsonPath("$[0].replies[0].id").value(reply));
        mvc.perform(get("/api/v1/posts/" + question)).andExpect(jsonPath("$.commentCount").value(2));
    }

    @Test
    void parentMustBelongToSamePost() throws Exception {
        Long other = id(mvc.perform(json(post("/api/v1/posts"), asker,
                "{\"type\":\"STORY\",\"title\":\"다른 글\",\"body\":\"b\"}")).andReturn().getResponse().getContentAsString());
        Long top = comment(answerer, null, "답변");
        mvc.perform(json(post("/api/v1/posts/" + other + "/comments"), answerer,
                        "{\"body\":\"엉뚱한 부모\",\"parentId\":" + top + "}"))
                .andExpect(jsonPath("$.code").value("PARENT_COMMENT_NOT_FOUND"));
        mvc.perform(json(post("/api/v1/posts/999999/comments"), answerer, "{\"body\":\"x\"}"))
                .andExpect(status().isNotFound());
        mvc.perform(post("/api/v1/posts/" + question + "/comments").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"body\":\"x\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void deletedCommentWithRepliesLeavesPlaceholder() throws Exception {
        Long top = comment(answerer, null, "지울 답변");
        comment(asker, top, "답글");
        Long lonely = comment(answerer, null, "혼자 있는 댓글");

        mvc.perform(delete("/api/v1/comments/" + top).with(login(asker)).with(csrf()))
                .andExpect(status().isForbidden());
        mvc.perform(delete("/api/v1/comments/" + top).with(login(answerer)).with(csrf()))
                .andExpect(status().isNoContent());
        mvc.perform(delete("/api/v1/comments/" + lonely).with(login(answerer)).with(csrf()))
                .andExpect(status().isNoContent());

        mvc.perform(get("/api/v1/posts/" + question + "/comments"))
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].removed").value(true))
                .andExpect(jsonPath("$[0].body").doesNotExist())
                .andExpect(jsonPath("$[0].author").doesNotExist())
                .andExpect(jsonPath("$[0].replies.length()").value(1));
        mvc.perform(get("/api/v1/posts/" + question)).andExpect(jsonPath("$.commentCount").value(1));
        mvc.perform(json(patch("/api/v1/comments/" + top), answerer, "{\"body\":\"되살리기\"}"))
                .andExpect(status().isNotFound());
    }

    @Test
    void updateChecksAuthorAndSecrets() throws Exception {
        Long c = comment(answerer, null, "원래");
        mvc.perform(json(patch("/api/v1/comments/" + c), asker, "{\"body\":\"남이 수정\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(json(patch("/api/v1/comments/" + c), answerer, "{\"body\":\"ghp_" + "a".repeat(36) + "\"}"))
                .andExpect(jsonPath("$.code").value("SECRET_DETECTED"));
        mvc.perform(json(patch("/api/v1/comments/" + c), answerer, "{\"body\":\"고침\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.body").value("고침"));
    }

    @Test
    void onlyAskerAcceptsOthersAnswer() throws Exception {
        Long answer = comment(answerer, null, "답변");
        Long own = comment(asker, null, "내 댓글");
        String accept = "{\"commentId\":" + answer + "}";

        mvc.perform(json(put("/api/v1/posts/" + question + "/accepted-comment"), answerer, accept))
                .andExpect(status().isForbidden());
        mvc.perform(json(put("/api/v1/posts/" + question + "/accepted-comment"), asker, "{\"commentId\":" + own + "}"))
                .andExpect(jsonPath("$.code").value("CANNOT_ACCEPT_OWN"));
        mvc.perform(json(put("/api/v1/posts/" + question + "/accepted-comment"), asker, accept))
                .andExpect(status().isNoContent());

        mvc.perform(get("/api/v1/posts/" + question)).andExpect(jsonPath("$.acceptedCommentId").value(answer));
        mvc.perform(get("/api/v1/posts/" + question + "/comments")).andExpect(jsonPath("$[0].accepted").value(true));
        mvc.perform(get("/api/v1/posts").param("type", "QUESTION").param("unanswered", "true"))
                .andExpect(jsonPath("$.items[?(@.id == " + question + ")]").isEmpty());

        Long story = id(mvc.perform(json(post("/api/v1/posts"), asker,
                "{\"type\":\"STORY\",\"title\":\"이야기\",\"body\":\"b\"}")).andReturn().getResponse().getContentAsString());
        String res = mvc.perform(json(post("/api/v1/posts/" + story + "/comments"), answerer, "{\"body\":\"댓글\"}"))
                .andReturn().getResponse().getContentAsString();
        mvc.perform(json(put("/api/v1/posts/" + story + "/accepted-comment"), asker, "{\"commentId\":" + id(res) + "}"))
                .andExpect(jsonPath("$.code").value("NOT_QUESTION"));

        // 채택된 답변이 지워지면 다시 답변을 기다리는 질문이 된다
        mvc.perform(delete("/api/v1/comments/" + answer).with(login(answerer)).with(csrf()))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/v1/posts/" + question)).andExpect(jsonPath("$.acceptedCommentId").doesNotExist());
    }

    @Test
    void adminHideKeepsCountRight() throws Exception {
        Long c = comment(answerer, null, "숨길 댓글");
        commentService.hide(c);
        commentService.hide(c);
        mvc.perform(get("/api/v1/posts/" + question)).andExpect(jsonPath("$.commentCount").value(0));
        org.assertj.core.api.Assertions.assertThat(commentService.findAuthorId(c)).contains(answerer);
    }

    private Long comment(Long userId, Long parentId, String body) throws Exception {
        String res = mvc.perform(json(post("/api/v1/posts/" + question + "/comments"), userId,
                        "{\"body\":\"" + body + "\"" + (parentId == null ? "" : ",\"parentId\":" + parentId) + "}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return id(res);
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
