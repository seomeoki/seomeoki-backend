package com.seomeoki.user.dto;

import java.util.Locale;
import java.util.Set;

// 닉네임 규칙. 멘션에서 끝을 구분할 수 있게 한글, 영문, 숫자, 밑줄만 허용
public final class Nicknames {

    public static final String PATTERN = "^[가-힣A-Za-z0-9_]{2,20}$";
    public static final String MESSAGE = "닉네임은 2자에서 20자의 한글, 영문, 숫자, 밑줄만 쓸 수 있습니다";

    private static final Set<String> RESERVED = Set.of("me", "recommended", "admin");

    public static boolean isReserved(String name) {
        return RESERVED.contains(name.toLowerCase(Locale.ROOT));
    }

    private Nicknames() {
    }
}
