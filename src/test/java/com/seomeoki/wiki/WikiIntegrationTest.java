package com.seomeoki.wiki;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.seomeoki.IntegrationTest;
import com.seomeoki.auth.LoginUser;
import com.seomeoki.user.entity.User;
import com.seomeoki.user.entity.UserRole;
import com.seomeoki.user.repository.UserRepository;
import com.seomeoki.wiki.dto.WikiEditRequest;
import com.seomeoki.wiki.service.WikiConflictException;
import com.seomeoki.wiki.service.WikiService;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

class WikiIntegrationTest extends IntegrationTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    UserRepository userRepository;

    @Autowired
    WikiService wikiService;

    @Autowired
    JdbcTemplate jdbc;

    @Test
    void createAndRead() throws Exception {
        Long editor = newUser(UserRole.MEMBER);
        String title = "Claude Code " + unique();
        String slug = title.toLowerCase().replace(' ', '-');

        create(editor, title, "첫 본문")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.slug").value(slug))
                .andExpect(jsonPath("$.revisionNo").value(1))
                .andExpect(jsonPath("$.lastEditor.id").value(editor))
                .andExpect(jsonPath("$.lastEditor.withdrawn").value(false));

        mvc.perform(get("/api/v1/wiki/" + slug))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.body").value("첫 본문"))
                .andExpect(jsonPath("$.kind").value("TOOL"));

        create(editor, title.toUpperCase(), "중복")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("WIKI_SLUG_TAKEN"))
                .andExpect(jsonPath("$.slug").value(slug));
    }

    @Test
    void reservedNamesUseFreeAddressesAndDuplicatesReturnTheExistingSlug() throws Exception {
        Long editor = newUser(UserRole.MEMBER);
        create(editor, "New-1", "기존 주소").andExpect(status().isCreated());
        create(editor, "New", "새 문서 제목").andExpect(status().isCreated())
                .andExpect(jsonPath("$.slug").value("new-2"));
        create(editor, "NEW", "중복 제목").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("WIKI_SLUG_TAKEN"))
                .andExpect(jsonPath("$.slug").value("new-2"));
        create(editor, "Recent", "최근 문서 제목").andExpect(status().isCreated())
                .andExpect(jsonPath("$.slug").value("recent-1"));
        mvc.perform(get("/api/v1/wiki/new-1")).andExpect(jsonPath("$.body").value("기존 주소"));
        mvc.perform(get("/api/v1/wiki/new-2")).andExpect(jsonPath("$.title").value("New"));
        mvc.perform(get("/api/v1/wiki/recent-1")).andExpect(jsonPath("$.title").value("Recent"));
        mvc.perform(get("/api/v1/wiki/recent")).andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isArray());
    }

    @Test
    void createValidation() throws Exception {
        Long editor = newUser(UserRole.MEMBER);
        create(editor, "주소/깨짐", "본문").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("title"));
        create(editor, "비밀 " + unique(), "키 sk-abcdefghijklmnopqrstuvwxyz123456")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("SECRET_DETECTED"));
        mvc.perform(post("/api/v1/wiki").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"방문자\",\"kind\":\"TERM\",\"body\":\"본문\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void editWithStaleBaseRevisionIsConflict() throws Exception {
        Long a = newUser(UserRole.MEMBER);
        Long b = newUser(UserRole.MEMBER);
        String slug = slug(create(a, "충돌 " + unique(), "원본"));

        edit(a, slug, "에이 수정", 1).andExpect(status().isOk()).andExpect(jsonPath("$.revisionNo").value(2));
        edit(b, slug, "비 수정", 1)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("WIKI_CONFLICT"))
                .andExpect(jsonPath("$.current.revisionNo").value(2))
                .andExpect(jsonPath("$.current.body").value("에이 수정"))
                .andExpect(jsonPath("$.current.editor.id").value(a));
        edit(b, slug, "합친 수정", 2).andExpect(status().isOk()).andExpect(jsonPath("$.revisionNo").value(3));
    }

    @Test
    void limitsSummaryForNewRevisions() throws Exception {
        Long member = newUser(UserRole.MEMBER);
        String create = """
                {"title":"요약 %s","kind":"TERM","body":"기록","summary":"%s"}
                """;
        String title = unique();
        String summary = "가".repeat(80);
        mvc.perform(post("/api/v1/wiki").with(login(member)).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content(create.formatted(title, summary + "나")))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.fieldErrors[0].field").value("summary"));
        String slug = slug(mvc.perform(post("/api/v1/wiki").with(login(member)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(create.formatted(title, summary)))
                .andExpect(status().isCreated()));
        String edit = """
                {"body":"바뀐 내용","baseRevisionNo":1,"summary":"%s"}
                """;
        mvc.perform(put("/api/v1/wiki/" + slug).with(login(member)).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content(edit.formatted(summary + "나")))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.fieldErrors[0].field").value("summary"));
        mvc.perform(put("/api/v1/wiki/" + slug).with(login(member)).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content(edit.formatted(summary)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.revisionNo").value(2));
    }

    @Test
    void appliesNewMemberLinkLimitWhenPublishingAWikiRevision() throws Exception {
        Long fresh = newUser(UserRole.MEMBER);
        Long established = newUser(UserRole.MEMBER);
        jdbc.update("update users set created_at = now() - interval '8 days' where id = ?", established);
        String two = "https://example.com/a https://example.com/b";
        String three = two + " https://example.com/c";
        String title = "위키 검증 " + unique();
        create(fresh, title, three).andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("NEW_MEMBER_LINK_LIMIT"));
        String slug = slug(create(established, title, three).andExpect(status().isCreated()));
        edit(fresh, slug, three, 1).andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("NEW_MEMBER_LINK_LIMIT"));
        edit(fresh, slug, two, 1).andExpect(status().isOk());
        revert(fresh, slug, 1, 2).andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("NEW_MEMBER_LINK_LIMIT"));
        for (int base = 2; base <= 5; base++) {
            edit(fresh, slug, two, base).andExpect(status().isOk()).andExpect(jsonPath("$.revisionNo").value(base + 1));
        }
        revert(established, slug, 1, 6).andExpect(status().isOk()).andExpect(jsonPath("$.body").value(three));
    }

    @Test
    void concurrentEditsOnSameBaseSaveOnlyOne() throws Exception {
        Long a = newUser(UserRole.MEMBER);
        String slug = slug(create(a, "동시 " + unique(), "원본"));
        int threads = 4;
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        List<Future<Boolean>> results = new ArrayList<>();
        for (int i = 0; i < threads; i++) {
            String body = "동시 수정 " + i;
            results.add(pool.submit(() -> {
                start.await();
                try {
                    wikiService.edit(a, false, slug, new WikiEditRequest(body, null, 1, null));
                    return true;
                } catch (WikiConflictException e) {
                    return false;
                }
            }));
        }
        start.countDown();
        int saved = 0;
        for (Future<Boolean> f : results) {
            saved += f.get() ? 1 : 0;
        }
        pool.shutdown();
        assertThat(saved).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from wiki_revisions r join wiki_documents d"
                + " on d.id = r.document_id where d.slug = ?", Long.class, slug)).isEqualTo(2);
    }

    @Test
    void lockedDocumentOnlyAdminCanEdit() throws Exception {
        Long member = newUser(UserRole.MEMBER);
        Long admin = newUser(UserRole.ADMIN);
        String slug = slug(create(member, "잠금 " + unique(), "원본"));
        wikiService.setLocked(slug, true);

        edit(member, slug, "회원 수정", 1)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("WIKI_LOCKED"));
        mvc.perform(put("/api/v1/wiki/" + slug + "/sources/1").with(login(member)).with(csrf()))
                .andExpect(status().isForbidden());
        edit(admin, slug, "운영자 수정", 1).andExpect(status().isOk());
        mvc.perform(get("/api/v1/wiki/" + slug)).andExpect(jsonPath("$.locked").value(true));
    }

    @Test
    void historyAndRevert() throws Exception {
        Long a = newUser(UserRole.MEMBER);
        String slug = slug(create(a, "이력 " + unique(), "일판"));
        edit(a, slug, "이판", 1);
        edit(a, slug, "삼판", 2);

        mvc.perform(get("/api/v1/wiki/" + slug + "/revisions").param("size", "2"))
                .andExpect(jsonPath("$.items[0].revisionNo").value(3))
                .andExpect(jsonPath("$.items[0].body").doesNotExist())
                .andExpect(jsonPath("$.items[1].revisionNo").value(2))
                .andExpect(jsonPath("$.nextCursor").value("2"));
        mvc.perform(get("/api/v1/wiki/" + slug + "/revisions").param("cursor", "2"))
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].revisionNo").value(1));
        mvc.perform(get("/api/v1/wiki/" + slug + "/revisions/1"))
                .andExpect(jsonPath("$.body").value("일판"));
        mvc.perform(get("/api/v1/wiki/" + slug + "/revisions/9"))
                .andExpect(status().isNotFound());

        revert(a, slug, 1, 2).andExpect(status().isConflict());
        revert(a, slug, 3, 3).andExpect(status().isBadRequest());
        revert(a, slug, 1, 3)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.revisionNo").value(4))
                .andExpect(jsonPath("$.body").value("일판"));
        mvc.perform(get("/api/v1/wiki/" + slug + "/revisions/4"))
                .andExpect(jsonPath("$.revertedFrom").value(1))
                .andExpect(jsonPath("$.summary").value("1판으로 되돌림"));

        mvc.perform(get("/api/v1/wiki/recent").param("size", "1"))
                .andExpect(jsonPath("$.items[0].slug").value(slug))
                .andExpect(jsonPath("$.items[0].revisionNo").value(4));
    }

    @Test
    void listByKind() throws Exception {
        Long a = newUser(UserRole.MEMBER);
        String u = unique();
        mvc.perform(post("/api/v1/wiki").with(login(a)).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"title\":\"용어 " + u + "\",\"kind\":\"TERM\",\"body\":\"뜻\"}"))
                .andExpect(status().isCreated());
        mvc.perform(get("/api/v1/wiki").param("kind", "TERM"))
                .andExpect(jsonPath("$.items[0].title").value("용어 " + u))
                .andExpect(jsonPath("$.items[*].kind").value(org.hamcrest.Matchers.everyItem(
                        org.hamcrest.Matchers.is("TERM"))));
        mvc.perform(get("/api/v1/wiki").param("kind", "WRONG")).andExpect(status().isBadRequest());
    }

    @Test
    void sourcesLinkOnlyPublishedRecipeOrQuestion() throws Exception {
        Long a = newUser(UserRole.MEMBER);
        String slug = slug(create(a, "근거 " + unique(), "본문"));
        Long recipe = newPost(a, "RECIPE", "PUBLISHED");
        Long story = newPost(a, "STORY", "PUBLISHED");
        Long hidden = newPost(a, "QUESTION", "HIDDEN");

        mvc.perform(put("/api/v1/wiki/" + slug + "/sources/" + recipe).with(login(a)).with(csrf()))
                .andExpect(status().isNoContent());
        mvc.perform(put("/api/v1/wiki/" + slug + "/sources/" + recipe).with(login(a)).with(csrf()))
                .andExpect(status().isNoContent());
        mvc.perform(put("/api/v1/wiki/" + slug + "/sources/" + story).with(login(a)).with(csrf()))
                .andExpect(status().isBadRequest());
        mvc.perform(put("/api/v1/wiki/" + slug + "/sources/" + hidden).with(login(a)).with(csrf()))
                .andExpect(status().isBadRequest());

        mvc.perform(get("/api/v1/wiki/" + slug))
                .andExpect(jsonPath("$.sources.length()").value(1))
                .andExpect(jsonPath("$.sources[0].postId").value(recipe))
                .andExpect(jsonPath("$.sources[0].deleted").value(false));

        jdbc.update("update posts set status = 'DELETED' where id = ?", recipe);
        mvc.perform(get("/api/v1/wiki/" + slug))
                .andExpect(jsonPath("$.sources[0].deleted").value(true))
                .andExpect(jsonPath("$.sources[0].title").doesNotExist());

        mvc.perform(delete("/api/v1/wiki/" + slug + "/sources/" + recipe).with(login(a)).with(csrf()))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/v1/wiki/" + slug)).andExpect(jsonPath("$.sources.length()").value(0));
    }

    @Test
    void withdrawnEditorIsAnonymous() throws Exception {
        Long a = newUser(UserRole.MEMBER);
        String slug = slug(create(a, "탈퇴 " + unique(), "본문"));
        jdbc.update("update users set status = 'WITHDRAWN', nickname = null where id = ?", a);

        mvc.perform(get("/api/v1/wiki/" + slug))
                .andExpect(jsonPath("$.body").value("본문"))
                .andExpect(jsonPath("$.lastEditor.withdrawn").value(true))
                .andExpect(jsonPath("$.lastEditor.id").doesNotExist());
        mvc.perform(get("/api/v1/wiki/" + slug + "/revisions"))
                .andExpect(jsonPath("$.items[0].editor.withdrawn").value(true))
                .andExpect(jsonPath("$.items[0].editor.nickname").doesNotExist());
    }

    @Test
    void recentByTopicUsesSourcePostTopics() throws Exception {
        Long a = newUser(UserRole.MEMBER);
        // 글의 주제에 외래 키가 있어 실제 주제를 만든다
        String topicSlug = "t" + unique();
        long topic = jdbc.queryForObject(
                "insert into topics (slug, name, sort_order, active) values (?, ?, 10000, false) returning id",
                Long.class, topicSlug, topicSlug);
        String first = slug(create(a, "주제 첫 " + unique(), "본문"));
        String second = slug(create(a, "주제 둘 " + unique(), "본문"));
        String other = slug(create(a, "주제 밖 " + unique(), "본문"));
        Long inTopic = newPost(a, "RECIPE", "PUBLISHED");
        Long unlinkedInTopic = newPost(a, "QUESTION", "PUBLISHED");
        Long outTopic = newPost(a, "RECIPE", "PUBLISHED");
        jdbc.update("update posts set topic_id = ? where id in (?, ?)", topic, inTopic, unlinkedInTopic);
        wikiService.addSource(false, first, inTopic);
        wikiService.addSource(false, second, inTopic);
        wikiService.addSource(false, other, outTopic);
        edit(a, first, "새 본문", 1);

        assertThat(wikiService.recentByTopic(topic, 10)).extracting("slug").containsExactly(first, second);
        assertThat(wikiService.recentByTopic(topic, 1)).hasSize(1);

        jdbc.update("update posts set status = 'HIDDEN' where id = ?", inTopic);
        assertThat(wikiService.recentByTopic(topic, 10)).isEmpty();
    }

    @Test
    void relatedPostsPreferTheNamedToolAndExcludeSourcesBeforeLimiting() throws Exception {
        Long editor = newUser(UserRole.MEMBER);
        String toolName = "도구" + unique();
        String slug = slug(create(editor, toolName, "도구 설명"));
        Long tool = jdbc.queryForObject("insert into tools (slug, name) values (?, ?) returning id",
                Long.class, slug, toolName.toUpperCase());
        relatedPost(editor, "QUESTION", "PUBLISHED", "질문", tool);
        Long second = relatedPost(editor, "QUESTION", "PUBLISHED", "다음 질문", tool);
        Long third = relatedPost(editor, "RECIPE", "PUBLISHED", "활용 방법", tool);
        Long fourth = relatedPost(editor, "RECIPE", "PUBLISHED", "다른 활용 방법", tool);
        Long source = relatedPost(editor, "RECIPE", "PUBLISHED", "근거 글", tool);
        wikiService.addSource(false, slug, source);
        relatedPost(editor, "STORY", "PUBLISHED", toolName, tool);
        relatedPost(editor, "QUESTION", "HIDDEN", toolName, tool);
        relatedPost(editor, "QUESTION", "PUBLISHED", toolName, null);

        mvc.perform(get("/api/v1/wiki/" + slug + "/related-posts"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$[0].id").value(fourth))
                .andExpect(jsonPath("$[1].id").value(third))
                .andExpect(jsonPath("$[2].id").value(second));
    }

    @Test
    void relatedPostsMatchLiteralTitlesWithoutLoggingASearch() throws Exception {
        Long editor = newUser(UserRole.MEMBER);
        String title = "용어_" + unique();
        String slug = slug(create(editor, title, "문서"));
        Long match = relatedPost(editor, "QUESTION", "PUBLISHED", "질문 " + title.toUpperCase(), null);
        relatedPost(editor, "QUESTION", "PUBLISHED", title.replace('_', 'X'), null);
        relatedPost(editor, "QUESTION", "DELETED", title, null);

        mvc.perform(get("/api/v1/wiki/" + slug + "/related-posts"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(match));
        assertThat(jdbc.queryForObject("select count(*) from search_logs where query = ?", Long.class, title))
                .isZero();
        mvc.perform(get("/api/v1/search").param("q", title)).andExpect(status().isOk());
        assertThat(jdbc.queryForObject("select count(*) from search_logs where query = ?", Long.class, title))
                .isEqualTo(1);
    }

    @Test
    void relatedWikiListsOnlyDocumentsThatUseThePublishedPost() throws Exception {
        Long editor = newUser(UserRole.MEMBER);
        Long source = newPost(editor, "QUESTION", "PUBLISHED");
        Long otherPost = newPost(editor, "RECIPE", "PUBLISHED");
        Long unlinked = newPost(editor, "QUESTION", "PUBLISHED");
        String first = slug(create(editor, "근거 첫 " + unique(), "본문"));
        String second = slug(create(editor, "근거 둘 " + unique(), "본문"));
        String other = slug(create(editor, "다른 근거 " + unique(), "본문"));
        wikiService.addSource(false, first, source);
        wikiService.addSource(false, second, source);
        wikiService.addSource(false, other, otherPost);
        edit(editor, first, "수정 본문", 1).andExpect(status().isOk());

        String url = "/api/v1/posts/{id}/wiki";
        mvc.perform(get(url, source)).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].id").isNumber())
                .andExpect(jsonPath("$[0].slug").value(first))
                .andExpect(jsonPath("$[0].title").isString())
                .andExpect(jsonPath("$[0].kind").value("TOOL"))
                .andExpect(jsonPath("$[0].revisionNo").value(2))
                .andExpect(jsonPath("$[0].updatedAt").isString())
                .andExpect(jsonPath("$[1].slug").value(second));
        mvc.perform(get(url, unlinked)).andExpect(status().isOk()).andExpect(jsonPath("$").isEmpty());
        mvc.perform(get(url, Long.MAX_VALUE)).andExpect(status().isNotFound());
        for (String state : List.of("HIDDEN", "DELETED")) {
            jdbc.update("update posts set status = ? where id = ?", state, source);
            mvc.perform(get(url, source)).andExpect(status().isNotFound());
        }
    }

    @Test
    void missingDocumentIs404() throws Exception {
        mvc.perform(get("/api/v1/wiki/없는-문서-" + unique()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("WIKI_NOT_FOUND"));
    }

    private ResultActions create(Long user, String title, String body) throws Exception {
        return mvc.perform(post("/api/v1/wiki").with(login(user)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"title\":\"" + title + "\",\"kind\":\"TOOL\",\"body\":\"" + body + "\"}"));
    }

    private ResultActions edit(Long user, String slug, String body, int base) throws Exception {
        return mvc.perform(put("/api/v1/wiki/" + slug).with(login(user)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"body\":\"" + body + "\",\"summary\":\"수정\",\"baseRevisionNo\":" + base + "}"));
    }

    private ResultActions revert(Long user, String slug, int no, int base) throws Exception {
        return mvc.perform(post("/api/v1/wiki/" + slug + "/revert").with(login(user)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"revisionNo\":" + no + ",\"baseRevisionNo\":" + base + "}"));
    }

    private String slug(ResultActions created) throws Exception {
        return com.jayway.jsonpath.JsonPath.read(created.andReturn().getResponse().getContentAsString(), "$.slug");
    }

    private Long newPost(Long author, String type, String status) {
        return jdbc.queryForObject("insert into posts (author_id, type, title, body, status)"
                + " values (?, ?, '글', '본문', ?) returning id", Long.class, author, type, status);
    }

    private Long relatedPost(Long author, String type, String status, String title, Long tool) {
        Long id = jdbc.queryForObject("insert into posts (author_id, type, title, body, status)"
                + " values (?, ?, ?, '본문', ?) returning id", Long.class, author, type, title, status);
        if (tool != null) {
            jdbc.update("insert into post_tools (post_id, tool_id) values (?, ?)", id, tool);
        }
        return id;
    }

    private Long newUser(UserRole role) {
        User user = onboardedMember();
        user.changeRole(role);
        return userRepository.save(user).getId();
    }

    private static String unique() {
        return UUID.randomUUID().toString().substring(0, 8);
    }

    private RequestPostProcessor login(Long id) {
        return authentication(new UsernamePasswordAuthenticationToken(new LoginUser(id), null, List.of()));
    }
}
