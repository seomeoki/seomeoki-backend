package com.seomeoki.wiki.repository;

import com.seomeoki.wiki.WikiKind;
import com.seomeoki.wiki.dto.EditorResponse;
import com.seomeoki.wiki.dto.RevisionResponse;
import com.seomeoki.wiki.dto.SourceResponse;
import com.seomeoki.wiki.dto.WikiSummaryResponse;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

// 화면용 조회는 편집자와 근거 글을 함께 읽어야 해서 SQL로 쓴다
@Repository
public class WikiQueryRepository {

    private static final String REVISION_SELECT = """
            select r.id, d.slug, d.title, r.revision_no, %s as body, r.editor_id, u.nickname,
                   u.profile_image_url, u.status as editor_status, r.summary, r.reverted_from, r.created_at
            from wiki_revisions r
            join wiki_documents d on d.id = r.document_id
            left join users u on u.id = r.editor_id
            """;

    private final JdbcClient jdbc;

    public WikiQueryRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public List<Long> findRelatedPostIds(Long documentId, String title) {
        return jdbc.sql("""
                        with matched_tools as (
                            select id from tools where active and lower(name) = lower(:title)
                        )
                        select p.id from posts p
                        where p.status = 'PUBLISHED' and p.type in ('RECIPE', 'QUESTION')
                          and not exists (select 1 from wiki_sources s
                                          where s.document_id = :document and s.post_id = p.id)
                          and (exists (select 1 from post_tools pt join matched_tools t on t.id = pt.tool_id
                                       where pt.post_id = p.id)
                               or (not exists (select 1 from matched_tools)
                                   and strpos(lower(p.title), lower(:title)) > 0))
                        order by p.id desc limit 3
                        """)
                .param("document", documentId).param("title", title)
                .query(Long.class).list();
    }

    // 예약 주소와 숫자 접미사 주소가 동시에 배정되지 않도록 한다
    public void lockReservedSlug(String slug) {
        jdbc.sql("select pg_advisory_xact_lock(hashtext('wiki_slug'), hashtext(:slug))")
                .param("slug", slug).query((rs, i) -> true).single();
    }

    public List<WikiSummaryResponse> findDocuments(WikiKind kind, long cursor, int limit) {
        return jdbc.sql("""
                        select id, slug, title, kind, current_revision_no, updated_at from wiki_documents
                        where (cast(:kind as varchar) is null or kind = :kind) and id < :cursor
                        order by id desc limit :limit
                        """)
                .param("kind", kind == null ? null : kind.name())
                .param("cursor", cursor)
                .param("limit", limit)
                .query(WikiQueryRepository::summary)
                .list();
    }

    public List<WikiSummaryResponse> findBySourcePost(Long postId) {
        return jdbc.sql("""
                        select d.id, d.slug, d.title, d.kind, d.current_revision_no, d.updated_at
                        from wiki_sources s join wiki_documents d on d.id = s.document_id
                        join posts p on p.id = s.post_id
                        where p.id = :postId and p.status = 'PUBLISHED'
                        order by d.updated_at desc, d.id desc
                        """)
                .param("postId", postId)
                .query(WikiQueryRepository::summary)
                .list();
    }

    // 주제에 속한 게시 중인 글을 근거 글로 둔 문서를 최근 수정순으로
    public List<WikiSummaryResponse> findByTopic(Long topicId, int limit) {
        return jdbc.sql("""
                        select d.id, d.slug, d.title, d.kind, d.current_revision_no, d.updated_at from wiki_documents d
                        where exists (select 1 from wiki_sources s join posts p on p.id = s.post_id
                                      where s.document_id = d.id and p.topic_id = :topic and p.status = 'PUBLISHED')
                        order by d.updated_at desc, d.id desc limit :limit
                        """)
                .param("topic", topicId)
                .param("limit", limit)
                .query(WikiQueryRepository::summary)
                .list();
    }

    // 최근 수정은 모든 문서의 판을 새것부터
    public List<RevisionResponse> findRecentRevisions(long cursor, int limit) {
        return jdbc.sql(REVISION_SELECT.formatted("null") + " where r.id < :cursor order by r.id desc limit :limit")
                .param("cursor", cursor)
                .param("limit", limit)
                .query(WikiQueryRepository::revision)
                .list();
    }

    public List<RevisionResponse> findRevisions(Long documentId, int cursor, int limit) {
        return jdbc.sql(REVISION_SELECT.formatted("null")
                        + " where r.document_id = :doc and r.revision_no < :cursor order by r.revision_no desc limit :limit")
                .param("doc", documentId)
                .param("cursor", cursor)
                .param("limit", limit)
                .query(WikiQueryRepository::revision)
                .list();
    }

    public Optional<RevisionResponse> findRevision(Long documentId, int revisionNo) {
        return jdbc.sql(REVISION_SELECT.formatted("r.body")
                        + " where r.document_id = :doc and r.revision_no = :no")
                .param("doc", documentId)
                .param("no", revisionNo)
                .query(WikiQueryRepository::revision)
                .optional();
    }

    public List<SourceResponse> findSources(Long documentId) {
        return jdbc.sql("""
                        select p.id, p.type, p.title, p.status from wiki_sources s join posts p on p.id = s.post_id
                        where s.document_id = :doc order by s.id
                        """)
                .param("doc", documentId)
                .query((rs, i) -> {
                    boolean deleted = !"PUBLISHED".equals(rs.getString("status"));
                    return new SourceResponse(rs.getLong("id"), rs.getString("type"),
                            deleted ? null : rs.getString("title"), deleted);
                })
                .list();
    }

    // 근거 글로 걸 수 있는 글인지. 게시 상태의 레시피와 질문만 허용한다
    public boolean isLinkablePost(Long postId) {
        return jdbc.sql("""
                        select count(*) from posts
                        where id = :id and status = 'PUBLISHED' and type in ('RECIPE', 'QUESTION')
                        """)
                .param("id", postId)
                .query(Long.class)
                .single() > 0;
    }

    public void addSource(Long documentId, Long postId) {
        jdbc.sql("insert into wiki_sources (document_id, post_id) values (:doc, :post) on conflict do nothing")
                .param("doc", documentId)
                .param("post", postId)
                .update();
    }

    public void removeSource(Long documentId, Long postId) {
        jdbc.sql("delete from wiki_sources where document_id = :doc and post_id = :post")
                .param("doc", documentId)
                .param("post", postId)
                .update();
    }

    private static WikiSummaryResponse summary(ResultSet rs, int i) throws SQLException {
        return new WikiSummaryResponse(rs.getLong("id"), rs.getString("slug"), rs.getString("title"),
                WikiKind.valueOf(rs.getString("kind")), rs.getInt("current_revision_no"),
                rs.getTimestamp("updated_at").toInstant());
    }

    private static RevisionResponse revision(ResultSet rs, int i) throws SQLException {
        Timestamp created = rs.getTimestamp("created_at");
        return new RevisionResponse(rs.getLong("id"), rs.getString("slug"), rs.getString("title"),
                rs.getInt("revision_no"), rs.getString("body"),
                EditorResponse.of(rs.getObject("editor_id", Long.class), rs.getString("nickname"),
                        rs.getString("profile_image_url"), rs.getString("editor_status")),
                rs.getString("summary"), rs.getObject("reverted_from", Integer.class), created.toInstant());
    }
}
