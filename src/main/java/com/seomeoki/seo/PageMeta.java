package com.seomeoki.seo;

// 공유 미리보기에 채울 값. image는 없으면 null, content는 검색엔진이 읽을 본문 HTML로 이미 이스케이프되어 있다
public record PageMeta(String title, String description, String image, String path, boolean noindex, String content) {
    public PageMeta(String title, String description, String image, String path) {
        this(title, description, image, path, false, "");
    }

    public PageMeta(String title, String description, String image, String path, String content) {
        this(title, description, image, path, false, content);
    }

    public static PageMeta unindexed() {
        return new PageMeta(null, null, null, null, true, "");
    }
}
