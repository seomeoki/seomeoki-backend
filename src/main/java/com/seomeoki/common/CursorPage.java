package com.seomeoki.common;

import java.util.List;
import java.util.function.Function;

// 커서 방식 목록 응답. 다음 페이지가 없으면 nextCursor는 null
public record CursorPage<T>(List<T> items, String nextCursor) {

    // size보다 하나 더 조회한 결과를 받아 다음 페이지 여부를 판단한다
    public static <T> CursorPage<T> of(List<T> fetched, int size, Function<T, String> cursorOf) {
        if (fetched.size() <= size) {
            return new CursorPage<>(fetched, null);
        }
        List<T> items = fetched.subList(0, size);
        return new CursorPage<>(List.copyOf(items), cursorOf.apply(items.get(size - 1)));
    }
}
