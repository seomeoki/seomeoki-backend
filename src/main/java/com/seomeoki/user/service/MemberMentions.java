package com.seomeoki.user.service;

import com.seomeoki.user.repository.UserRepository;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class MemberMentions {

    private static final Pattern MENTION = Pattern.compile("(?<![\\w가-힣@])@([가-힣A-Za-z0-9_]{2,20})(?![\\w가-힣])");
    private static final int BATCH_SIZE = 1000;
    private final UserRepository users;

    public static Set<String> extract(String body) {
        Set<String> names = new LinkedHashSet<>();
        if (body != null) {
            Matcher matcher = MENTION.matcher(body);
            while (matcher.find()) {
                names.add(matcher.group(1));
            }
        }
        return names;
    }

    public Set<String> resolve(Set<String> candidates) {
        List<String> names = new ArrayList<>(candidates);
        Set<String> members = new HashSet<>();
        for (int start = 0; start < names.size(); start += BATCH_SIZE) {
            members.addAll(users.findMentionedNicknames(names.subList(start, Math.min(start + BATCH_SIZE, names.size()))));
        }
        return members;
    }
}
