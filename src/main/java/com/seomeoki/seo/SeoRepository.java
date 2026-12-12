package com.seomeoki.seo;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

// 미리보기와 사이트맵은 여러 기능의 공개 데이터를 읽기만 하므로 SQL로 한곳에서 읽는다
@Repository
public class SeoRepository {

    // body는 설명용, content는 본문 전체. prompt와 tools는 레시피에만 있다
    public record Source(String title, String body, String image, boolean noindex, String content, String prompt,
            String tools) {
        Source(String title, String body, String image) {
            this(title, body, image, false, body, null, null);
        }
    }

    public record Entry(String path, Instant lastModified) {
    }

    private final JdbcClient jdbc;

    public SeoRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    // 레시피는 한 줄 소개를 미리보기 설명으로 쓴다
    public Optional<Source> post(long id) {
        return jdbc.sql("""
                        select p.space = 'COMMUNITY' as noindex, coalesce(p.title, left(p.body, 60)) as title,
                               coalesce(rd.summary, p.body) as body,
                               (select i.url from post_images i where i.post_id = p.id order by i.sort_order limit 1) as image,
                               p.body as content, rd.prompt,
                               (select string_agg(t.name || coalesce(' ' || pt.model_name, ''), ', ' order by t.sort_order)
                                from post_tools pt join tools t on t.id = pt.tool_id where pt.post_id = p.id) as tools
                        from posts p left join recipe_details rd on rd.post_id = p.id
                        where p.id = :id and p.status = 'PUBLISHED'
                        """)
                .param("id", id)
                .query((rs, i) -> new Source(rs.getString("title"), rs.getString("body"), rs.getString("image"),
                        rs.getBoolean("noindex"), rs.getString("content"), rs.getString("prompt"), rs.getString("tools")))
                .optional();
    }

    public Optional<Source> wiki(String slug) {
        return jdbc.sql("""
                        select d.title, r.body from wiki_documents d
                        join wiki_revisions r on r.document_id = d.id and r.revision_no = d.current_revision_no
                        where d.slug = :slug
                        """)
                .param("slug", slug)
                .query((rs, i) -> new Source(rs.getString("title"), rs.getString("body"), null))
                .optional();
    }

    public Optional<Source> user(String nickname) {
        return jdbc.sql("select nickname, bio, profile_image_url from users where nickname = :n and status <> 'WITHDRAWN'")
                .param("n", nickname)
                .query((rs, i) -> new Source(rs.getString("nickname"), rs.getString("bio"),
                        rs.getString("profile_image_url")))
                .optional();
    }

    public Optional<Source> topic(String slug) {
        return jdbc.sql("select name from topics where slug = :slug and active")
                .param("slug", slug)
                .query((rs, i) -> new Source(rs.getString("name"), null, null))
                .optional();
    }

    // 사이트맵 한 파일의 한도 50000개 안에서 최근 것부터
    public List<Entry> sitemapEntries(int limit) {
        return jdbc.sql("""
                        select path, last_modified from (
                            select '/topics/' || slug as path, created_at as last_modified, 0 as kind, id from topics where active
                            union all
                            select '/wiki/' || slug, updated_at, 1, id from wiki_documents
                            union all
                            select '/posts/' || id, updated_at, 2, id from posts
                            where space = 'SERVICE' and status = 'PUBLISHED'
                            union all
                            select '/users/' || nickname, created_at, 3, id from users
                            where nickname is not null and status <> 'WITHDRAWN'
                        ) e order by kind, last_modified desc limit :limit
                        """)
                .param("limit", limit)
                .query((rs, i) -> new Entry(rs.getString("path"), rs.getTimestamp("last_modified").toInstant()))
                .list();
    }
}
