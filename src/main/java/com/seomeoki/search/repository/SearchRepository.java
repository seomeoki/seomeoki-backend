package com.seomeoki.search.repository;

import com.seomeoki.search.dto.EmptySearchQuery;
import com.seomeoki.search.dto.WikiSearchItem;
import com.seomeoki.wiki.WikiKind;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class SearchRepository {

    private final JdbcClient jdbc;

    public SearchRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    // 게시 중인 글의 제목, 본문, 태그, 레시피의 한 줄 소개와 프롬프트에서 찾는다. 최신순
    // 주제와 도구는 글 목록과 같이 slug로 거른다
    public List<Long> findPostIds(String pattern, String type, String topicSlug, String toolSlug, long cursor,
            int limit) {
        return jdbc.sql("""
                        select p.id from posts p
                        where p.space = 'SERVICE' and p.status = 'PUBLISHED' and p.id < :cursor
                          and (cast(:type as varchar) is null or p.type = :type)
                          and (cast(:topic as varchar) is null
                               or p.topic_id = (select id from topics where slug = :topic))
                          and (cast(:tool as varchar) is null
                               or exists (select 1 from post_tools pt join tools tl on tl.id = pt.tool_id
                                          where pt.post_id = p.id and tl.slug = :tool))
                          and (p.title ilike :pattern or p.body ilike :pattern
                               or exists (select 1 from post_tags pt join tags t on t.id = pt.tag_id
                                          where pt.post_id = p.id and t.name ilike :pattern)
                               or exists (select 1 from recipe_details rd where rd.post_id = p.id
                                          and (rd.summary ilike :pattern or rd.prompt ilike :pattern)))
                        order by p.id desc limit :limit
                        """)
                .param("pattern", pattern)
                .param("type", type)
                .param("topic", topicSlug)
                .param("tool", toolSlug)
                .param("cursor", cursor)
                .param("limit", limit)
                .query(Long.class)
                .list();
    }

    // 위키는 제목과 현재 판의 본문에서 찾는다
    public List<WikiSearchItem> findWiki(String pattern, long cursor, int limit) {
        return jdbc.sql("""
                        select d.id, d.slug, d.title, d.kind, left(r.body, 150) as excerpt, d.updated_at
                        from wiki_documents d
                        join wiki_revisions r on r.document_id = d.id and r.revision_no = d.current_revision_no
                        where d.id < :cursor and (d.title ilike :pattern or r.body ilike :pattern)
                        order by d.id desc limit :limit
                        """)
                .param("pattern", pattern)
                .param("cursor", cursor)
                .param("limit", limit)
                .query((rs, i) -> new WikiSearchItem(rs.getLong("id"), rs.getString("slug"), rs.getString("title"),
                        WikiKind.valueOf(rs.getString("kind")), rs.getString("excerpt"),
                        rs.getTimestamp("updated_at").toInstant()))
                .list();
    }

    // 결과 없는 검색어를 많이 찾은 순서로 100개까지
    public List<EmptySearchQuery> findEmptyQueries(int days) {
        return jdbc.sql("""
                        select query, count(*) as cnt, max(created_at) as last_at from search_logs
                        where result_count = 0 and created_at > now() - make_interval(days => :days)
                        group by query order by cnt desc, last_at desc limit 100
                        """)
                .param("days", days)
                .query((rs, i) -> new EmptySearchQuery(rs.getString("query"), rs.getLong("cnt"),
                        rs.getTimestamp("last_at").toInstant()))
                .list();
    }

    public void log(String query, int resultCount) {
        jdbc.sql("insert into search_logs (query, result_count) values (:query, :count)")
                .param("query", query)
                .param("count", resultCount)
                .update();
    }
}
