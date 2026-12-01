package com.seomeoki.search.service;

import com.seomeoki.common.CursorPage;
import com.seomeoki.post.dto.PostSummaryResponse;
import com.seomeoki.post.entity.Post;
import com.seomeoki.post.entity.PostType;
import com.seomeoki.post.repository.PostRepository;
import com.seomeoki.search.SearchScope;
import com.seomeoki.search.dto.EmptySearchQuery;
import com.seomeoki.search.dto.SearchResponse;
import com.seomeoki.search.dto.WikiSearchItem;
import com.seomeoki.search.repository.SearchRepository;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SearchService {

    private final SearchRepository searchRepository;
    private final PostRepository postRepository;

    public SearchService(SearchRepository searchRepository, PostRepository postRepository) {
        this.searchRepository = searchRepository;
        this.postRepository = postRepository;
    }

    // ILIKE의 특수 문자를 글자 그대로 찾도록 바꾼다
    static String likePattern(String query) {
        return "%" + query.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
    }

    // 첫 장 요청마다 검색어와 결과 수를 남긴다. 결과 수는 첫 장에 담긴 개수라 size를 넘지 않는다
    @Transactional
    public SearchResponse search(String rawQuery, SearchScope scope, PostType type, Long topicId, Long cursor,
            int size) {
        String query = rawQuery.trim();
        String pattern = likePattern(query);
        long from = cursor == null ? Long.MAX_VALUE : cursor;

        CursorPage<PostSummaryResponse> posts = scope == SearchScope.WIKI ? null
                : postPage(searchRepository.findPostIds(pattern, type == null ? null : type.name(), topicId,
                        scope == SearchScope.POSTS ? from : Long.MAX_VALUE, size + 1), size);
        // 위키에는 글 유형과 주제가 없으므로 그 조건이 있으면 위키는 찾지 않는다
        boolean wikiIncluded = scope != SearchScope.POSTS && type == null && topicId == null;
        CursorPage<WikiSearchItem> wiki = !wikiIncluded ? null
                : CursorPage.of(searchRepository.findWiki(pattern,
                        scope == SearchScope.WIKI ? from : Long.MAX_VALUE, size + 1), size, w -> String.valueOf(w.id()));

        if (cursor == null) {
            searchRepository.log(query, (posts == null ? 0 : posts.items().size())
                    + (wiki == null ? 0 : wiki.items().size()));
        }
        return new SearchResponse(query, posts, wiki);
    }

    @Transactional(readOnly = true)
    public List<EmptySearchQuery> emptyQueries(int days) {
        return searchRepository.findEmptyQueries(days);
    }

    // 글 카드는 홈 목록과 같은 응답을 쓴다
    // ponytail: 작성자와 태그를 글마다 지연 조회한다. size가 50 이하라 둔다. 느려지면 글 쪽 일괄 조회 메서드로 바꾼다
    private CursorPage<PostSummaryResponse> postPage(List<Long> ids, int size) {
        Map<Long, Post> byId = postRepository.findAllById(ids).stream()
                .collect(Collectors.toMap(Post::getId, Function.identity()));
        List<PostSummaryResponse> fetched = ids.stream().map(byId::get).map(PostSummaryResponse::from).toList();
        return CursorPage.of(fetched, size, p -> String.valueOf(p.id()));
    }
}
