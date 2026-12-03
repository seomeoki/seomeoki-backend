package com.seomeoki.post;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.seomeoki.IntegrationTest;
import com.seomeoki.auth.LoginUser;
import com.seomeoki.common.ApiException;
import com.seomeoki.file.dto.PresignRequest;
import com.seomeoki.file.service.FileService;
import com.seomeoki.post.dto.PostUpdateRequest;
import com.seomeoki.post.service.PostService;
import com.seomeoki.user.entity.User;
import com.seomeoki.user.entity.UserStatus;
import com.seomeoki.user.repository.UserRepository;
import java.util.List;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.HeadObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadObjectResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

@TestPropertySource(properties = "app.community.enabled=true")
class PostIntegrationTest extends IntegrationTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    UserRepository userRepository;

    @Autowired
    PostService postService;

    @Autowired
    FileService fileService;

    @Autowired
    TransactionTemplate transactions;

    @Autowired
    JdbcTemplate jdbc;

    @MockitoBean
    S3Client storage;

    Long author;
    Long other;

    @BeforeEach
    void setUp() {
        author = userRepository.save(onboardedMember()).getId();
        other = userRepository.save(onboardedMember()).getId();
    }

    @Test
    void createAndReadPost() throws Exception {
        String image = fileService.presignImage(author, new PresignRequest("image/png", 1024L)).fileUrl();
        when(storage.headObject(any(HeadObjectRequest.class)))
                .thenReturn(HeadObjectResponse.builder().build());
        Long id = create(author, """
                {"type":"TIP","title":"팁 제목","body":"본문","topicId":7,
                 "tags":["#claude"," 프롬프트 ","claude"],"imageUrls":["%s"]}
                """.formatted(image));
        mvc.perform(get("/api/v1/posts/" + id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.type").value("TIP"))
                .andExpect(jsonPath("$.author.id").value(author))
                .andExpect(jsonPath("$.topicId").value(7))
                .andExpect(jsonPath("$.tags.length()").value(2))
                .andExpect(jsonPath("$.tags[0]").value("claude"))
                .andExpect(jsonPath("$.imageUrls[0]").value(image))
                .andExpect(jsonPath("$.likeCount").value(0));
    }

    @Test
    void communityBoardsAreSeparateAndValidateChanges() throws Exception {
        String collection = "/api/v1/community/posts";
        mvc.perform(post(collection).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"board\":\"FREE\",\"title\":\"첫 글\",\"body\":\"본문\"}"))
                .andExpect(status().isUnauthorized());
        String response = mvc.perform(json(post(collection), author,
                        "{\"board\":\"FREE\",\"title\":\"첫 글\",\"body\":\"본문\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.space").value("COMMUNITY"))
                .andExpect(jsonPath("$.type").value("STORY"))
                .andExpect(jsonPath("$.board").value("FREE"))
                .andReturn().getResponse().getContentAsString();
        long id = ((Number) JsonPath.read(response, "$.id")).longValue();
        mvc.perform(get(collection).param("board", "FREE").param("size", "1"))
                .andExpect(jsonPath("$.items[0].id").value(id));
        mvc.perform(get(collection).param("board", "AI_DEV"))
                .andExpect(jsonPath("$.items[?(@.id == " + id + ")]").isEmpty());
        mvc.perform(get(collection).param("board", "OTHER")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/posts"))
                .andExpect(jsonPath("$.items[?(@.id == " + id + ")]").isEmpty());
        String detail = "/api/v1/posts/" + id;
        for (String fields : List.of("{\"board\":\"AI_DEV\"}", "{\"topicId\":null}", "{\"tools\":[]}",
                "{\"recipe\":null}", "{\"title\":\" \"}")) {
            mvc.perform(json(patch(detail), author, fields))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_INPUT"));
        }
        mvc.perform(json(patch(detail), author, "{\"title\":\"다음 글\"}")).andExpect(status().isOk());
        mvc.perform(get(detail)).andExpect(jsonPath("$.title").value("다음 글"))
                .andExpect(jsonPath("$.board").value("FREE"));
    }

    @Test
    void visitorCannotWrite() throws Exception {
        mvc.perform(post("/api/v1/posts").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":\"STORY\",\"title\":\"t\",\"body\":\"b\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void keepQuestionSectionBoundaryWithItsBody() throws Exception {
        String problem = "날짜 " + Character.toString(0x20000) + "\n\n## 해 본 것\n\n직접 쓴 제목\n\n" + "~".repeat(3) + "md\n예시";
        String body = problem + "\n\n## 해 본 것\n\n날짜 형식을 바꿨습니다";
        String question = """
                {"type":"QUESTION","title":"서식 질문","body":"%s","questionAttemptsOffset":%d,
                 "topicId":1,"tools":[{"toolId":1}]}""";
        Long id = create(author, question.formatted(body.replace("\n", "\\n"), problem.length()));
        String path = "/api/v1/posts/" + id;
        mvc.perform(get(path))
                .andExpect(jsonPath("$.body").value(body))
                .andExpect(jsonPath("$.questionAttemptsOffset").value(problem.length()));
        mvc.perform(json(patch(path), author, "{\"title\":\"새 제목\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.questionAttemptsOffset").value(problem.length()));
        mvc.perform(json(patch(path), author, "{\"questionAttemptsOffset\":9}"))
                .andExpect(status().isBadRequest());
        mvc.perform(json(patch(path), author, "{\"body\":\"다른 본문\",\"questionAttemptsOffset\":2}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("questionAttemptsOffset"));
        mvc.perform(json(post("/api/v1/posts"), author,
                "{\"type\":\"STORY\",\"body\":\"글\\n\\n## 해 본 것\\n\\n방법\",\"questionAttemptsOffset\":1}"))
                .andExpect(status().isBadRequest());
        mvc.perform(get(path)).andExpect(jsonPath("$.body").value(body));
        mvc.perform(json(patch(path), author, "{\"body\":\"이전 클라이언트에서 수정한 질문\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.questionAttemptsOffset").doesNotExist());
        mvc.perform(get(path)).andExpect(jsonPath("$.body").value("이전 클라이언트에서 수정한 질문"));
    }

    @Test
    void concurrentLegacyEditClearsTheBoundarySetByTheFirstWriter() throws Exception {
        Long id = create(author, """
                {"type":"QUESTION","title":"질문","body":"처음 본문","topicId":1,"tools":[{"toolId":1}]}
                """);
        PostUpdateRequest structured = new PostUpdateRequest();
        structured.setBody("질문\n\n## 해 본 것\n\n첫 시도");
        structured.setQuestionAttemptsOffset("질문".length());
        PostUpdateRequest legacy = new PostUpdateRequest();
        legacy.setBody("이전 클라이언트에서 수정한 본문");

        try (var pool = Executors.newSingleThreadExecutor()) {
            var second = transactions.execute(status -> {
                postService.update(author, id, structured);
                int firstPid = jdbc.queryForObject("select pg_backend_pid()", Integer.class);
                var pending = pool.submit(() -> postService.update(author, id, legacy));
                // 두 번째 수정이 실제로 첫 트랜잭션을 기다릴 때 커밋한다
                await().atMost(10, TimeUnit.SECONDS).until(() -> jdbc.queryForObject(
                        "select exists (select 1 from pg_stat_activity where ? = any(pg_blocking_pids(pid)))",
                        Boolean.class, firstPid));
                return pending;
            });
            second.get(10, TimeUnit.SECONDS);
        }
        mvc.perform(get("/api/v1/posts/" + id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.body").value(legacy.getBody()))
                .andExpect(jsonPath("$.questionAttemptsOffset").doesNotExist());
    }

    @Test
    void validatesInput() throws Exception {
        mvc.perform(json(post("/api/v1/posts"), author,
                        "{\"type\":\"STORY\",\"title\":\" \",\"body\":\"b\",\"tags\":[\"a\",\"b\",\"c\",\"d\",\"e\",\"f\"]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.fieldErrors.length()").value(1));
        // 이야기는 제목 없이 쓸 수 있고 질문은 제목이 있어야 한다
        mvc.perform(json(post("/api/v1/posts"), author, "{\"type\":\"STORY\",\"title\":\" \",\"body\":\"b\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.title").doesNotExist());
        mvc.perform(json(post("/api/v1/posts"), author,
                        "{\"type\":\"QUESTION\",\"body\":\"b\",\"tools\":[{\"toolId\":1}]}"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("title"));
        mvc.perform(json(post("/api/v1/posts"), author, "{\"type\":\"STORY\",\"title\":\"t\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("body"));
        mvc.perform(json(post("/api/v1/posts"), author,
                        "{\"type\":\"STORY\",\"title\":\"t\",\"body\":\"b\",\"imageUrls\":[\"https://evil.example/a.png\"]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_IMAGE_URL"));
        mvc.perform(json(post("/api/v1/posts"), author,
                        "{\"type\":\"STORY\",\"title\":\"t\",\"body\":\"b\",\"usedRecipeId\":1}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("USED_RECIPE_NOT_ALLOWED"));
    }

    @Test
    void secretBlocksSaveUntilConfirmed() throws Exception {
        String body = "{\"type\":\"STORY\",\"title\":\"t\",\"body\":\"설정\\nOPENAI_API_KEY=sk-abcdefghijklmnopqrstuvwxyz\"%s}";
        mvc.perform(json(post("/api/v1/posts"), author, body.formatted("")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("SECRET_DETECTED"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("body"))
                .andExpect(jsonPath("$.fieldErrors[0].message").value("2번째 줄에 API 키 형태의 값이 있습니다"));
        mvc.perform(json(post("/api/v1/posts"), author, body.formatted(",\"confirm\":true")))
                .andExpect(status().isCreated());
    }

    @Test
    void listFiltersAndPagesByCursor() throws Exception {
        // 이 테스트만 일상 주제를 쓴다
        Long topic = 9L;
        Long q1 = create(author, "{\"type\":\"QUESTION\",\"title\":\"q1\",\"body\":\"b\",\"tools\":[{\"toolId\":1}],\"topicId\":" + topic + "}");
        Long s1 = create(author, "{\"type\":\"STORY\",\"title\":\"s1\",\"body\":\"b\",\"topicId\":" + topic + "}");
        Long q2 = create(author, "{\"type\":\"QUESTION\",\"title\":\"q2\",\"body\":\"b\",\"tools\":[{\"toolId\":1}],\"topicId\":" + topic + "}");

        String first = mvc.perform(get("/api/v1/posts").param("topic", "daily-life").param("size", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].id").value(q2))
                .andExpect(jsonPath("$.items[1].id").value(s1))
                .andExpect(jsonPath("$.nextCursor").value(s1.toString()))
                .andReturn().getResponse().getContentAsString();
        String cursor = JsonPath.read(first, "$.nextCursor");
        mvc.perform(get("/api/v1/posts").param("topic", "daily-life").param("size", "2").param("cursor", cursor))
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].id").value(q1))
                .andExpect(jsonPath("$.nextCursor").doesNotExist());

        mvc.perform(get("/api/v1/posts").param("topic", "daily-life").param("type", "QUESTION")
                        .param("unanswered", "true"))
                .andExpect(jsonPath("$.items.length()").value(2));

        postService.hide(q2);
        mvc.perform(get("/api/v1/posts").param("topic", "daily-life"))
                .andExpect(jsonPath("$.items.length()").value(2));
        mvc.perform(get("/api/v1/posts/" + q2)).andExpect(status().isForbidden());
    }

    @Test
    void onlyAuthorUpdatesAndDeletes() throws Exception {
        Long id = create(author, "{\"type\":\"STORY\",\"title\":\"원래\",\"body\":\"b\",\"tags\":[\"x\"]}");

        mvc.perform(json(patch("/api/v1/posts/" + id), other, "{\"title\":\"남이 수정\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("NOT_POST_AUTHOR"));
        mvc.perform(json(patch("/api/v1/posts/" + id), author, "{\"title\":\"바꿈\",\"tags\":[]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("바꿈"))
                .andExpect(jsonPath("$.body").value("b"))
                .andExpect(jsonPath("$.tags.length()").value(0));

        mvc.perform(delete("/api/v1/posts/" + id).with(login(other)).with(csrf()))
                .andExpect(status().isForbidden());
        mvc.perform(delete("/api/v1/posts/" + id).with(login(author)).with(csrf()))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/v1/posts/" + id)).andExpect(status().isGone());
        mvc.perform(json(patch("/api/v1/posts/" + id), author, "{\"title\":\"x\"}"))
                .andExpect(status().isNotFound());
    }

    @Test
    void moderationOnlyRestoresHiddenPosts() throws Exception {
        Long postId = create(author, """
                {"type":"STORY","body":"게시 상태 확인"}
                """);
        assertThatExceptionOfType(ApiException.class).isThrownBy(() -> postService.republish(postId))
                .extracting(ApiException::getCode).isEqualTo("POST_NOT_HIDDEN");
        postService.hide(postId, "확인 중");
        postService.republish(postId);
        mvc.perform(get("/api/v1/posts/" + postId)).andExpect(status().isOk());

        postService.delete(author, postId);
        assertStaysDeleted(postId);
    }

    @Test
    void withdrawalAndPendingModerationLeaveThePostDeleted() throws Exception {
        Long postId = create(author, "{\"type\":\"STORY\",\"body\":\"처리 중인 글\"}");
        postService.hide(postId);
        CyclicBarrier start = new CyclicBarrier(2);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var withdrawal = pool.submit(() -> {
                start.await(10, TimeUnit.SECONDS);
                return postService.deleteAllByAuthor(author);
            });
            var moderation = pool.submit(() -> {
                start.await(10, TimeUnit.SECONDS);
                try {
                    postService.republish(postId);
                } catch (ApiException e) {
                    assertThat(e.getCode()).isEqualTo("POST_DELETED");
                }
                return null;
            });
            assertThat(withdrawal.get(30, TimeUnit.SECONDS)).isEqualTo(1);
            moderation.get(30, TimeUnit.SECONDS);
        }
        mvc.perform(get("/api/v1/posts/" + postId)).andExpect(status().isGone());
    }

    @Test
    void withdrawnAuthorIsAnonymousAndPostsCanBeDeletedAll() throws Exception {
        Long kept = create(author, "{\"type\":\"STORY\",\"title\":\"남김\",\"body\":\"b\"}");
        Long hidden = create(other, "{\"type\":\"STORY\",\"title\":\"숨김\",\"body\":\"b\"}");
        Long shown = create(other, "{\"type\":\"TIP\",\"title\":\"게시\",\"body\":\"b\"}");
        postService.hide(hidden);

        User withdrawn = userRepository.findById(author).orElseThrow();
        withdrawn.changeStatus(UserStatus.WITHDRAWN);
        userRepository.save(withdrawn);
        mvc.perform(get("/api/v1/posts/" + kept))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.author.id").doesNotExist())
                .andExpect(jsonPath("$.author.nickname").doesNotExist())
                .andExpect(jsonPath("$.author.withdrawn").value(true));

        org.assertj.core.api.Assertions.assertThat(postService.deleteAllByAuthor(other)).isEqualTo(2);
        assertStaysDeleted(shown);
        assertStaysDeleted(hidden);
        mvc.perform(get("/api/v1/posts/" + kept)).andExpect(status().isOk());
    }

    private void assertStaysDeleted(Long id) throws Exception {
        assertThatExceptionOfType(ApiException.class).isThrownBy(() -> postService.hide(id))
                .extracting(ApiException::getCode).isEqualTo("POST_DELETED");
        assertThatExceptionOfType(ApiException.class).isThrownBy(() -> postService.republish(id))
                .extracting(ApiException::getCode).isEqualTo("POST_DELETED");
        mvc.perform(get("/api/v1/posts/" + id)).andExpect(status().isGone());
    }

    @Test
    void summariesKeepOrderAndSkipUnpublished() throws Exception {
        Long a = create(author, "{\"type\":\"STORY\",\"title\":\"a\",\"body\":\"b\"}");
        Long b = create(author, "{\"type\":\"TIP\",\"title\":\"b\",\"body\":\"b\"}");
        Long c = create(author, "{\"type\":\"STORY\",\"title\":\"c\",\"body\":\"b\"}");
        postService.hide(b);
        org.assertj.core.api.Assertions.assertThat(postService.summaries(List.of(c, b, a, 999999L)))
                .extracting(com.seomeoki.post.dto.PostSummaryResponse::id)
                .containsExactly(c, a);
        org.assertj.core.api.Assertions.assertThat(postService.summaries(List.of())).isEmpty();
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
