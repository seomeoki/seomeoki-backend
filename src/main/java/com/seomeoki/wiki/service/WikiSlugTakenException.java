package com.seomeoki.wiki.service;

import com.seomeoki.common.ApiException;
import org.springframework.http.HttpStatus;

public class WikiSlugTakenException extends ApiException {

    private final String slug;

    public WikiSlugTakenException(String slug) {
        super(HttpStatus.CONFLICT, "WIKI_SLUG_TAKEN", "같은 주소를 쓰는 문서가 이미 있습니다");
        this.slug = slug;
    }

    public String getSlug() {
        return slug;
    }
}
