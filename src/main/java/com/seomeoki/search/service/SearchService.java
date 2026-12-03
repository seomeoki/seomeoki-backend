package com.seomeoki.search.service;

import com.seomeoki.common.CursorPage;
import com.seomeoki.post.dto.PostSummaryResponse;
import com.seomeoki.post.entity.PostType;
import com.seomeoki.post.service.PostService;
import com.seomeoki.search.SearchScope;
import com.seomeoki.search.dto.EmptySearchQuery;
import com.seomeoki.search.dto.SearchResponse;
import com.seomeoki.search.dto.WikiSearchItem;
import com.seomeoki.search.repository.SearchRepository;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SearchService {

    private final SearchRepository searchRepository;
    private final PostService postService;

    public SearchService(SearchRepository searchRepository, PostService postService) {
        this.searchRepository = searchRepository;
        this.postService = postService;
    }

    // ILIKE의 특수 문자를 글자 그대로 찾도록 바꾼다
    static String likePattern(String query) {
        return "%" + query.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
    }

    // 첫 장 요청마다 검색어와 결과 수를 남긴다. 결과 수는 첫 장에 담긴 개수라 size를 넘지 않는다
    @Transactional
    public SearchResponse search(String rawQuery, SearchScope scope, PostType type, String topic, String tool,
            Long cursor, int size) {
        return search(rawQuery, scope, type, topic, tool, cursor, size, true);
    }

    @Transactional(readOnly = true)
    public SearchResponse searchForAgent(String rawQuery, SearchScope scope, PostType type, String topic, String tool,
            Long cursor, int size) {
        return search(rawQuery, scope, type, topic, tool, cursor, size, false);
    }

    private SearchResponse search(String rawQuery, SearchScope scope, PostType type, String topic, String tool,
            Long cursor, int size, boolean recordSearch) {
        String query = rawQuery.trim();
        String pattern = likePattern(query);
        long from = cursor == null ? Long.MAX_VALUE : cursor;

        CursorPage<PostSummaryResponse> posts = scope == SearchScope.WIKI ? null
                : postPage(searchRepository.findPostIds(pattern, type == null ? null : type.name(), topic, tool,
                        scope == SearchScope.POSTS ? from : Long.MAX_VALUE, size + 1), size);
        // 위키에는 글 유형, 주제, 도구 조건이 없으므로 그 조건이 있으면 위키는 찾지 않는다
        boolean wikiIncluded = scope != SearchScope.POSTS && type == null && topic == null && tool == null;
        CursorPage<WikiSearchItem> wiki = !wikiIncluded ? null
                : CursorPage.of(searchRepository.findWiki(pattern,
                        scope == SearchScope.WIKI ? from : Long.MAX_VALUE, size + 1), size, w -> String.valueOf(w.id()));

        if (recordSearch && cursor == null) {
            searchRepository.log(query, (posts == null ? 0 : posts.items().size())
                    + (wiki == null ? 0 : wiki.items().size()));
        }
        return new SearchResponse(query, posts, wiki);
    }

    @Transactional(readOnly = true)
    public List<EmptySearchQuery> emptyQueries(int days) {
        return searchRepository.findEmptyQueries(days);
    }

    // 글 카드는 홈 목록과 같은 응답을 글 쪽 일괄 조회로 만든다. 받은 순서가 유지된다
    private CursorPage<PostSummaryResponse> postPage(List<Long> ids, int size) {
        return CursorPage.of(postService.summaries(ids), size, p -> String.valueOf(p.id()));
    }
}
