package com.seomeoki.post.dto;

import com.seomeoki.taxonomy.dto.TaxonomyItem;
import com.seomeoki.wiki.dto.WikiSummaryResponse;
import java.util.List;

// 주제별 공간 요약. 관련 위키 문서는 그 주제의 글을 근거로 연결한 문서를 최근 수정 순으로
public record TopicSpaceResponse(
        TaxonomyItem topic,
        List<PostSummaryResponse> popularRecipes,
        List<ActivePerson> activePeople,
        List<PostSummaryResponse> unansweredQuestions,
        List<WikiSummaryResponse> wikiDocuments) {

    public record ActivePerson(AuthorResponse user, int postCount) {
    }
}
