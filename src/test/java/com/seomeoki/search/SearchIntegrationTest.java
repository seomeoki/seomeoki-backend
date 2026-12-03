package com.seomeoki.search;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.seomeoki.IntegrationTest;
import com.seomeoki.user.entity.User;
import com.seomeoki.user.repository.UserRepository;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

class SearchIntegrationTest extends IntegrationTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    UserRepository userRepository;

    Long author;
    String key;

    @BeforeEach
    void setUp() {
        author = userRepository.save(User.newMember()).getId();
        // 테스트마다 겹치지 않는 검색어
        key = "검색" + UUID.randomUUID().toString().substring(0, 8);
    }

    @Test
    void findsPostsByTitleBodyAndTagAndWikiTogether() throws Exception {
        Long byTitle = post("TIP", key + " 제목", "본문", "PUBLISHED", null);
        Long byBody = post("QUESTION", "제목", "앞 " + key + " 뒤", "PUBLISHED", null);
        Long byTag = post("STORY", "제목", "본문", "PUBLISHED", null);
        tag(byTag, key + "태그");
        post("TIP", key, "숨김 글", "HIDDEN", null);
        jdbc.update("""
                insert into posts (author_id, type, title, body, status, space, board)
                values (?, 'STORY', ?, ?, 'PUBLISHED', 'COMMUNITY', 'FREE')
                """, author, key, "게시판 본문");
        wiki(key + " 문서", "위키 본문");

        mvc.perform(get("/api/v1/search").param("q", key))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.query").value(key))
                .andExpect(jsonPath("$.posts.items.length()").value(3))
                .andExpect(jsonPath("$.posts.items[0].id").value(byTag))
                .andExpect(jsonPath("$.posts.items[1].id").value(byBody))
                .andExpect(jsonPath("$.posts.items[2].id").value(byTitle))
                .andExpect(jsonPath("$.posts.items[0].author.id").value(author))
                .andExpect(jsonPath("$.wiki.items.length()").value(1))
                .andExpect(jsonPath("$.wiki.items[0].title").value(key + " 문서"));

        assertThat(jdbc.queryForObject("select result_count from search_logs where query = ?", Integer.class, key))
                .isEqualTo(4);
    }

    @Test
    void wikiMatchesOnlyCurrentRevision() throws Exception {
        Long doc = wiki("현재판 " + UUID.randomUUID().toString().substring(0, 6), key + " 옛 본문");
        jdbc.update("insert into wiki_revisions (document_id, revision_no, body) values (?, 2, '새 본문')", doc);
        jdbc.update("update wiki_documents set current_revision_no = 2 where id = ?", doc);

        mvc.perform(get("/api/v1/search").param("q", key).param("scope", "WIKI"))
                .andExpect(jsonPath("$.wiki.items.length()").value(0))
                .andExpect(jsonPath("$.posts").doesNotExist());
    }

    @Test
    void typeTopicAndToolFilterPostsAndSkipWiki() throws Exception {
        java.util.Map<String, Object> topic = jdbc.queryForMap("select id, slug from topics where active limit 1");
        java.util.Map<String, Object> tool = jdbc.queryForMap("select id, slug from tools where active limit 1");
        post("TIP", key, "본문", "PUBLISHED", null);
        Long question = post("QUESTION", key, "본문", "PUBLISHED", (Long) topic.get("id"));
        Long withTool = post("TIP", key, "본문", "PUBLISHED", null);
        jdbc.update("insert into post_tools (post_id, tool_id) values (?, ?)", withTool, tool.get("id"));
        wiki(key + " 문서", "본문");

        mvc.perform(get("/api/v1/search").param("q", key).param("type", "QUESTION"))
                .andExpect(jsonPath("$.posts.items.length()").value(1))
                .andExpect(jsonPath("$.posts.items[0].id").value(question))
                .andExpect(jsonPath("$.wiki").doesNotExist());
        mvc.perform(get("/api/v1/search").param("q", key).param("topic", (String) topic.get("slug")))
                .andExpect(jsonPath("$.posts.items.length()").value(1))
                .andExpect(jsonPath("$.posts.items[0].id").value(question))
                .andExpect(jsonPath("$.wiki").doesNotExist());
        mvc.perform(get("/api/v1/search").param("q", key).param("tool", (String) tool.get("slug")))
                .andExpect(jsonPath("$.posts.items.length()").value(1))
                .andExpect(jsonPath("$.posts.items[0].id").value(withTool))
                .andExpect(jsonPath("$.posts.items[0].tools[0].slug").value(tool.get("slug")));
        mvc.perform(get("/api/v1/search").param("q", key).param("topic", "no-such-topic"))
                .andExpect(jsonPath("$.posts.items.length()").value(0));
    }

    @Test
    void findsRecipeSummaryAndPrompt() throws Exception {
        Long recipe = post("RECIPE", "레시피 제목", "본문", "PUBLISHED", null);
        jdbc.update("insert into recipe_details (post_id, summary, difficulty, prompt, verified_at, stale_status)"
                + " values (?, '한 줄 소개', 'BEGINNER', ?, now(), 'NORMAL')", recipe, "프롬프트 " + key);
        mvc.perform(get("/api/v1/search").param("q", key).param("scope", "POSTS"))
                .andExpect(jsonPath("$.posts.items.length()").value(1))
                .andExpect(jsonPath("$.posts.items[0].id").value(recipe));
    }

    @Test
    void postCursorPaging() throws Exception {
        Long first = post("TIP", key + " 1", "본문", "PUBLISHED", null);
        Long second = post("TIP", key + " 2", "본문", "PUBLISHED", null);
        Long third = post("TIP", key + " 3", "본문", "PUBLISHED", null);

        mvc.perform(get("/api/v1/search").param("q", key).param("scope", "POSTS").param("size", "2"))
                .andExpect(jsonPath("$.posts.items[0].id").value(third))
                .andExpect(jsonPath("$.posts.items[1].id").value(second))
                .andExpect(jsonPath("$.posts.nextCursor").value(String.valueOf(second)));
        mvc.perform(get("/api/v1/search").param("q", key).param("scope", "POSTS").param("size", "2")
                        .param("cursor", String.valueOf(second)))
                .andExpect(jsonPath("$.posts.items.length()").value(1))
                .andExpect(jsonPath("$.posts.items[0].id").value(first));

        // 다음 장 요청은 기록하지 않는다
        assertThat(jdbc.queryForObject("select count(*) from search_logs where query = ?", Long.class, key))
                .isEqualTo(1);
    }

    @Test
    void noResultIsLoggedWithZero() throws Exception {
        mvc.perform(get("/api/v1/search").param("q", "  " + key + "  "))
                .andExpect(jsonPath("$.posts.items.length()").value(0))
                .andExpect(jsonPath("$.wiki.items.length()").value(0));
        assertThat(jdbc.queryForObject("select result_count from search_logs where query = ?", Integer.class, key))
                .isZero();
    }

    @Test
    void wildcardCharactersAreLiteral() throws Exception {
        post("TIP", key + " 100%", "본문", "PUBLISHED", null);
        post("TIP", key + " 1000", "본문", "PUBLISHED", null);
        mvc.perform(get("/api/v1/search").param("q", key + " 100%"))
                .andExpect(jsonPath("$.posts.items.length()").value(1));
    }

    @Test
    void invalidRequests() throws Exception {
        mvc.perform(get("/api/v1/search")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/search").param("q", "   ")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/search").param("q", "a".repeat(101))).andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/search").param("q", key).param("type", "WRONG")).andExpect(status().isBadRequest());
    }

    private Long post(String type, String title, String body, String status, Long topicId) {
        return jdbc.queryForObject("insert into posts (author_id, type, title, body, status, topic_id)"
                + " values (?, ?, ?, ?, ?, ?) returning id", Long.class, author, type, title, body, status, topicId);
    }

    private void tag(Long postId, String name) {
        Long tagId = jdbc.queryForObject("insert into tags (name) values (?) returning id", Long.class, name);
        jdbc.update("insert into post_tags (post_id, tag_id) values (?, ?)", postId, tagId);
    }

    private Long wiki(String title, String body) {
        Long doc = jdbc.queryForObject("insert into wiki_documents (slug, title, kind, current_revision_no)"
                + " values (?, ?, 'TERM', 1) returning id", Long.class, UUID.randomUUID().toString(), title);
        jdbc.update("insert into wiki_revisions (document_id, editor_id, revision_no, body) values (?, ?, 1, ?)",
                doc, author, body);
        return doc;
    }
}
