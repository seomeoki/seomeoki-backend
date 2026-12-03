package com.seomeoki.seo;

// 공유 미리보기에 채울 값. image는 없으면 null
public record PageMeta(String title, String description, String image, String path, boolean noindex) {
    public PageMeta(String title, String description, String image, String path) {
        this(title, description, image, path, false);
    }

    public static PageMeta unindexed() {
        return new PageMeta(null, null, null, null, true);
    }
}
