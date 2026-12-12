package com.seomeoki.seo;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.seomeoki.IntegrationTest;
import com.seomeoki.user.entity.User;
import com.seomeoki.user.repository.UserRepository;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

class SeoIntegrationTest extends IntegrationTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    UserRepository userRepository;

    @Test
    void postPageHasEscapedMetaTags() throws Exception {
        Long author = userRepository.save(User.newMember()).getId();
        Long id = jdbc.queryForObject("insert into posts (author_id, type, title, body, status) values"
                + " (?, 'TIP', ?, ?, 'PUBLISHED') returning id", Long.class, author,
                "<script>alert(1)</script> \"따옴표\" 팁", "**본문** 첫 줄");
        jdbc.update("insert into post_images (post_id, url, sort_order) values (?, 'https://img.test/a.png', 0)", id);

        mvc.perform(get("/posts/" + id))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith("text/html"))
                .andExpect(content().string(containsString(
                        "<title>&lt;script&gt;alert(1)&lt;/script&gt; &quot;따옴표&quot; 팁 | 써머키</title>")))
                .andExpect(content().string(containsString("<meta property=\"og:description\" content=\"본문 첫 줄\" />")))
                .andExpect(content().string(containsString("<meta property=\"og:image\" content=\"https://img.test/a.png\" />")))
                .andExpect(content().string(containsString("<link rel=\"canonical\" href=\"http://localhost:8080/posts/" + id + "\" />")))
                .andExpect(content().string(not(containsString("<script>alert(1)"))))
                .andExpect(content().string(containsString("<div id=\"root\"><h1>&lt;script&gt;")))
                .andExpect(content().string(containsString("<p>본문 첫 줄</p>")));
    }

    @Test
    void communityPostKeepsDefaultPreviewAndStaysOutOfSitemap() throws Exception {
        Long author = userRepository.save(User.newMember()).getId();
        Long id = jdbc.queryForObject("""
                insert into posts (author_id, type, title, body, status, space, board)
                values (?, 'STORY', '게시판 전용 제목', '게시판 전용 본문', 'PUBLISHED', 'COMMUNITY', 'FREE')
                returning id
                """, Long.class, author);
        jdbc.update("insert into post_images (post_id, url, sort_order) values (?, 'https://img.test/private.png', 0)", id);

        mvc.perform(get("/posts/" + id))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("<meta name=\"robots\" content=\"noindex\"")))
                .andExpect(content().string(not(containsString("게시판 전용"))))
                .andExpect(content().string(not(containsString("https://img.test/private.png"))));
        mvc.perform(get("/sitemap.xml"))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString("/posts/" + id + "</loc>"))));
    }

    @Test
    void recipeUsesSummary() throws Exception {
        Long author = userRepository.save(User.newMember()).getId();
        Long id = jdbc.queryForObject("insert into posts (author_id, type, title, body, status) values"
                + " (?, 'RECIPE', '레시피', '본문 앞부분', 'PUBLISHED') returning id", Long.class, author);
        jdbc.update("insert into recipe_details (post_id, summary, difficulty, prompt, verified_at, stale_status)"
                + " values (?, '한 줄 소개', 'BEGINNER', '프롬프트', now(), 'NORMAL')", id);
        mvc.perform(get("/posts/" + id))
                .andExpect(content().string(containsString("<meta property=\"og:description\" content=\"한 줄 소개\" />")));

        // 도구와 모델 이름은 설명과 본문에, 프롬프트는 본문에 들어간다
        java.util.Map<String, Object> tool = jdbc.queryForMap("select id, name from tools where active limit 1");
        jdbc.update("insert into post_tools (post_id, tool_id, model_name) values (?, ?, '모델 5')", id, tool.get("id"));
        jdbc.update("update recipe_details set prompt = '<b>표를 만들어 줘</b>' where post_id = ?", id);
        String used = tool.get("name") + " 모델 5";
        mvc.perform(get("/posts/" + id))
                .andExpect(content().string(containsString(
                        "<meta name=\"description\" content=\"" + used + " 프롬프트 레시피. 한 줄 소개\" />")))
                .andExpect(content().string(containsString("<p>사용한 AI: " + used + "</p>")))
                .andExpect(content().string(containsString("<h2>프롬프트</h2>\n<pre>&lt;b&gt;표를 만들어 줘&lt;/b&gt;</pre>")))
                .andExpect(content().string(containsString("<p>본문 앞부분</p>")));
    }

    @Test
    void hiddenOrMissingIs404WithPlainIndex() throws Exception {
        Long author = userRepository.save(User.newMember()).getId();
        Long hidden = jdbc.queryForObject("insert into posts (author_id, type, title, body, status) values"
                + " (?, 'TIP', '숨긴 글 제목', '본문', 'HIDDEN') returning id", Long.class, author);
        mvc.perform(get("/posts/" + hidden))
                .andExpect(status().isNotFound())
                .andExpect(content().string(not(containsString("숨긴 글 제목"))))
                .andExpect(content().string(containsString("<div id=\"root\"></div>")));
        mvc.perform(get("/posts/abc")).andExpect(status().isNotFound());
        mvc.perform(get("/wiki/없는-문서")).andExpect(status().isNotFound());
    }

    @Test
    void wikiUserAndTopicPages() throws Exception {
        String slug = "미리보기-" + UUID.randomUUID().toString().substring(0, 6);
        Long doc = jdbc.queryForObject("insert into wiki_documents (slug, title, kind, current_revision_no)"
                + " values (?, '미리보기 문서', 'TERM', 2) returning id", Long.class, slug);
        jdbc.update("insert into wiki_revisions (document_id, revision_no, body) values (?, 1, '옛 본문'), (?, 2, '새 본문')",
                doc, doc);
        mvc.perform(get("/wiki/" + slug))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("<meta property=\"og:description\" content=\"새 본문\" />")))
                .andExpect(content().string(containsString("<h1>미리보기 문서</h1>\n<p>새 본문</p>")));

        String nickname = "seo" + UUID.randomUUID().toString().substring(0, 6);
        Long user = userRepository.save(User.newMember()).getId();
        jdbc.update("update users set nickname = ?, bio = '소개 글' where id = ?", nickname, user);
        mvc.perform(get("/users/" + nickname))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("<title>" + nickname + " | 써머키</title>")))
                .andExpect(content().string(containsString("content=\"소개 글\"")));
        jdbc.update("update users set status = 'WITHDRAWN' where id = ?", user);
        mvc.perform(get("/users/" + nickname)).andExpect(status().isNotFound());

        // 다른 테스트가 주제 수를 세므로 기본으로 들어 있는 주제를 쓴다
        java.util.Map<String, Object> topic = jdbc.queryForMap("select slug, name from topics where active limit 1");
        mvc.perform(get("/topics/" + topic.get("slug")))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("<title>" + topic.get("name") + " | 써머키</title>")));
    }

    @Test
    void sitemapListsPublicPagesOnly() throws Exception {
        Long author = userRepository.save(User.newMember()).getId();
        Long shown = jdbc.queryForObject("insert into posts (author_id, type, title, body, status) values"
                + " (?, 'TIP', '공개', '본문', 'PUBLISHED') returning id", Long.class, author);
        Long deleted = jdbc.queryForObject("insert into posts (author_id, type, title, body, status) values"
                + " (?, 'TIP', '삭제', '본문', 'DELETED') returning id", Long.class, author);
        String slug = "지도-" + UUID.randomUUID().toString().substring(0, 6);
        jdbc.update("insert into wiki_documents (slug, title, kind, current_revision_no) values (?, ?, 'TERM', 1)",
                slug, slug);

        mvc.perform(get("/sitemap.xml"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith("application/xml"))
                .andExpect(content().string(containsString("<loc>http://localhost:8080/posts/" + shown + "</loc>")))
                .andExpect(content().string(not(containsString("/posts/" + deleted + "</loc>"))))
                .andExpect(content().string(containsString("<loc>http://localhost:8080/wiki/"
                        + org.springframework.web.util.UriUtils.encodePathSegment(slug, "UTF-8") + "</loc>")));
    }

    @Test
    void robots() throws Exception {
        mvc.perform(get("/robots.txt"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Disallow: /api/")))
                .andExpect(content().string(containsString("Disallow: /community")))
                .andExpect(content().string(containsString("Disallow: /agents")))
                .andExpect(content().string(containsString("Sitemap: http://localhost:8080/sitemap.xml")));
    }
}
