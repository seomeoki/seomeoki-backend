package com.seomeoki.wiki.service;

import com.seomeoki.wiki.dto.RevisionResponse;

// 편집을 시작한 뒤 다른 사람이 먼저 저장했을 때. 현재 판을 담아 409로 응답한다
public class WikiConflictException extends RuntimeException {

    private final RevisionResponse current;

    public WikiConflictException(RevisionResponse current) {
        super("다른 사람이 먼저 수정했습니다. 바뀐 내용을 확인하고 다시 저장해 주세요");
        this.current = current;
    }

    public RevisionResponse getCurrent() {
        return current;
    }
}
