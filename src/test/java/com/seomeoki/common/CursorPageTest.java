package com.seomeoki.common;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

class CursorPageTest {

    @Test
    void lastPageHasNoCursor() {
        CursorPage<Integer> page = CursorPage.of(List.of(3, 2), 2, String::valueOf);
        assertThat(page.items()).containsExactly(3, 2);
        assertThat(page.nextCursor()).isNull();
    }

    @Test
    void extraRowMeansNextCursorFromLastItem() {
        CursorPage<Integer> page = CursorPage.of(List.of(5, 4, 3), 2, String::valueOf);
        assertThat(page.items()).containsExactly(5, 4);
        assertThat(page.nextCursor()).isEqualTo("4");
    }
}
