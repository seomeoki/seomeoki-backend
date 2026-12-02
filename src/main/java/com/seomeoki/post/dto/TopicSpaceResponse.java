package com.seomeoki.post.dto;

import com.seomeoki.taxonomy.dto.TaxonomyItem;
import java.util.List;

// 주제별 공간 요약. 관련 위키 문서는 위키 기능이 머지된 뒤 채운다
public record TopicSpaceResponse(
        TaxonomyItem topic,
        List<PostSummaryResponse> popularRecipes,
        List<ActivePerson> activePeople,
        List<PostSummaryResponse> unansweredQuestions,
        List<Object> wikiDocuments) {

    public record ActivePerson(AuthorResponse user, int postCount) {
    }
}
