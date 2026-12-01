package com.seomeoki.recipe.entity;

import java.util.List;
import java.util.regex.Pattern;

// 셸 명령 블록, 삭제 명령, 외부에서 받아 바로 실행하는 형태를 찾는다
final class RiskyCommandDetector {

    private static final List<Pattern> PATTERNS = List.of(
            Pattern.compile("```\\s*(bash|sh|shell|zsh|console|powershell|ps1|cmd|bat)\\b", Pattern.CASE_INSENSITIVE),
            Pattern.compile("\\brm\\s+-[a-zA-Z]*[rf]"),
            Pattern.compile("\\b(sudo|mkfs(\\.\\w+)?|shred)\\s"),
            Pattern.compile("\\bdd\\s+if="),
            Pattern.compile("\\bchmod\\s+(-R\\s+)?777\\b"),
            Pattern.compile("\\b(Remove-Item\\b.*-Recurse|del\\s+/[sq]|rmdir\\s+/s|format\\s+[a-zA-Z]:)",
                    Pattern.CASE_INSENSITIVE),
            Pattern.compile("\\b(curl|wget|iwr|irm|Invoke-WebRequest|Invoke-RestMethod)\\b[^\\n|]*\\|\\s*(sudo\\s+)?"
                    + "(sh|bash|zsh|python3?|node|iex|Invoke-Expression)\\b", Pattern.CASE_INSENSITIVE),
            Pattern.compile("\\b(bash|sh|zsh)\\s+<\\(\\s*(curl|wget)\\b"),
            Pattern.compile("\\bgit\\s+(push\\s+(-f|--force)|reset\\s+--hard|clean\\s+-[a-z]*f)"),
            Pattern.compile("\\bdrop\\s+(table|database)\\b", Pattern.CASE_INSENSITIVE));

    private RiskyCommandDetector() {
    }

    static boolean detect(String prompt, List<String> steps) {
        return matches(prompt) || steps.stream().anyMatch(RiskyCommandDetector::matches);
    }

    private static boolean matches(String text) {
        return text != null && PATTERNS.stream().anyMatch(p -> p.matcher(text).find());
    }
}
