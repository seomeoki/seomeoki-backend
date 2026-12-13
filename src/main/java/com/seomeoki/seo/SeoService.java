package com.seomeoki.seo;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.util.HtmlUtils;
import org.springframework.web.util.UriUtils;

@Service
public class SeoService {

    static final int DESCRIPTION_LENGTH = 150;

    private static final String ROOT = "<div id=\"root\"></div>";

    private static final Pattern HOME_PREVIEW = Pattern.compile(
            "<!-- home-preview:start -->.*?<!-- home-preview:end -->", Pattern.DOTALL);

    private static final String FALLBACK_INDEX = """
            <!doctype html>
            <html lang="ko">
            <head><meta charset="UTF-8" /><title>써머키</title></head>
            <body><div id="root"></div></body>
            </html>
            """;

    private final SeoRepository seoRepository;
    private final String baseUrl;
    private final String siteName;
    private final String indexFile;

    public SeoService(SeoRepository seoRepository,
            @Value("${app.site.base-url:http://localhost:8080}") String baseUrl,
            @Value("${app.site.name:써머키}") String siteName,
            @Value("${app.frontend.index-file:}") String indexFile) {
        this.seoRepository = seoRepository;
        this.baseUrl = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
        this.siteName = siteName;
        this.indexFile = indexFile;
    }

    public Optional<PageMeta> post(String id) {
        long postId;
        try {
            postId = Long.parseLong(id);
        } catch (NumberFormatException e) {
            return Optional.empty();
        }
        return seoRepository.post(postId)
                .map(s -> s.noindex() ? PageMeta.unindexed() : postMeta(postId, s));
    }

    // 레시피는 사용한 도구와 모델, 프롬프트까지 본문에 넣어 검색어로 잡히게 한다
    private PageMeta postMeta(long id, SeoRepository.Source s) {
        String summary = describe(s.body());
        String description = s.tools() == null ? summary : cut(s.tools() + " 프롬프트 레시피. " + summary);
        StringBuilder html = new StringBuilder(heading(s.title()));
        if (s.prompt() != null) {
            html.append("<p>").append(esc(summary)).append("</p>\n");
        }
        if (s.tools() != null) {
            html.append("<p>사용한 AI: ").append(esc(s.tools())).append("</p>\n");
        }
        if (s.prompt() != null) {
            html.append("<h2>프롬프트</h2>\n<pre>").append(esc(s.prompt())).append("</pre>\n");
        }
        html.append(paragraphs(s.content()));
        return new PageMeta(s.title(), description, s.image(), "/posts/" + id, html.toString());
    }

    public Optional<PageMeta> wiki(String slug) {
        return seoRepository.wiki(slug)
                .map(s -> new PageMeta(s.title(), describe(s.body()), null, "/wiki/" + encode(slug),
                        heading(s.title()) + paragraphs(s.body())));
    }

    public Optional<PageMeta> user(String nickname) {
        return seoRepository.user(nickname)
                .map(s -> new PageMeta(s.title(), describe(s.body()), s.image(), "/users/" + encode(nickname),
                        heading(s.title()) + paragraphs(s.body())));
    }

    public Optional<PageMeta> topic(String slug) {
        return seoRepository.topic(slug)
                .map(s -> {
                    String description = s.title() + " 주제의 AI 프롬프트 레시피와 질문";
                    return new PageMeta(s.title(), description, null, "/topics/" + encode(slug),
                            heading(s.title()) + "<p>" + esc(description) + "</p>\n");
                });
    }

    private static String heading(String title) {
        return "<h1>" + esc(title) + "</h1>\n";
    }

    // 빈 줄로 나눈 덩어리를 문단으로 만든다
    static String paragraphs(String markdown) {
        StringBuilder html = new StringBuilder();
        for (String block : plain(markdown).split("\\n\\s*\\n")) {
            if (!block.isBlank()) {
                html.append("<p>").append(esc(block.trim())).append("</p>\n");
            }
        }
        return html.toString();
    }

    // 프론트엔드 index.html의 head에 제목과 미리보기 메타 태그를 채운다. 찾지 못했으면 앱 화면만 반환한다
    public String render(Optional<PageMeta> meta) {
        String index = index();
        if (meta.isPresent() && meta.get().noindex()) {
            return addHeadTags(index, "<meta name=\"robots\" content=\"noindex\" />\n");
        }
        String html = HOME_PREVIEW.matcher(index).replaceFirst("");
        if (meta.isEmpty()) {
            return html;
        }
        PageMeta m = meta.get();
        String title = esc(m.title() + " | " + siteName);
        StringBuilder tags = new StringBuilder()
                .append("<meta name=\"description\" content=\"").append(esc(m.description())).append("\" />\n")
                .append("<link rel=\"canonical\" href=\"").append(esc(baseUrl + m.path())).append("\" />\n")
                .append("<meta property=\"og:site_name\" content=\"").append(esc(siteName)).append("\" />\n")
                .append("<meta property=\"og:type\" content=\"article\" />\n")
                .append("<meta property=\"og:title\" content=\"").append(esc(m.title())).append("\" />\n")
                .append("<meta property=\"og:description\" content=\"").append(esc(m.description())).append("\" />\n")
                .append("<meta property=\"og:url\" content=\"").append(esc(baseUrl + m.path())).append("\" />\n")
                .append("<meta name=\"twitter:card\" content=\"")
                .append(m.image() == null ? "summary" : "summary_large_image").append("\" />\n");
        if (m.image() != null) {
            tags.append("<meta property=\"og:image\" content=\"").append(esc(m.image())).append("\" />\n");
        }
        String withTitle = html.replaceFirst("(?is)<title>.*?</title>", "<title>" + java.util.regex.Matcher.quoteReplacement(title) + "</title>");
        // 스크립트 전에도 본문을 읽을 수 있게 앱 자리에 넣는다. 앱이 그려지면 화면이 바뀐다
        String withContent = withTitle.replace(ROOT, "<div id=\"root\">" + m.content() + "</div>");
        return addHeadTags(withContent, tags);
    }

    private static String addHeadTags(String html, CharSequence tags) {
        int head = html.toLowerCase(java.util.Locale.ROOT).indexOf("</head>");
        return head < 0 ? html : html.substring(0, head) + tags + html.substring(head);
    }

    public String sitemap() {
        List<SeoRepository.Entry> entries = seoRepository.sitemapEntries(49999);
        StringBuilder xml = new StringBuilder("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
                .append("<urlset xmlns=\"http://www.sitemaps.org/schemas/sitemap/0.9\">\n")
                .append("<url><loc>").append(esc(baseUrl + "/")).append("</loc></url>\n");
        for (SeoRepository.Entry e : entries) {
            xml.append("<url><loc>").append(esc(baseUrl + encodePath(e.path()))).append("</loc><lastmod>")
                    .append(e.lastModified().toString(), 0, 10).append("</lastmod></url>\n");
        }
        return xml.append("</urlset>\n").toString();
    }

    public String robots() {
        return """
                User-agent: *
                Disallow: /api/
                Disallow: /admin
                Disallow: /write
                Disallow: /settings
                Disallow: /notifications
                Disallow: /onboarding
                Disallow: /search
                Disallow: /community
                Disallow: /agents
                Disallow: /claim
                Sitemap: %s/sitemap.xml
                """.formatted(baseUrl);
    }

    // Markdown 기호를 걷어 내고 한 줄로 줄인다
    static String describe(String markdown) {
        return cut(plain(markdown).replaceAll("\\s+", " ").trim());
    }

    private static String cut(String text) {
        return text.length() <= DESCRIPTION_LENGTH ? text : text.substring(0, DESCRIPTION_LENGTH);
    }

    // Markdown 기호만 걷어 내고 줄바꿈은 둔다
    private static String plain(String markdown) {
        if (markdown == null || markdown.isBlank()) {
            return "";
        }
        return markdown
                .replaceAll("(?s)```.*?```", " ")
                .replaceAll("!\\[[^\\]]*]\\([^)]*\\)", " ")
                .replaceAll("\\[([^\\]]*)]\\([^)]*\\)", "$1")
                .replaceAll("(?m)^\\s*(#{1,6}|>|[-*+]|\\d+\\.)\\s+", "")
                .replaceAll("[`*_~]", "");
    }

    private String index() {
        if (indexFile.isBlank()) {
            return FALLBACK_INDEX;
        }
        // ponytail: 요청마다 파일을 읽는다. 배포 뒤 바뀌는 파일이라 캐시하지 않음, 느려지면 수정 시각 기준 캐시
        try {
            return Files.readString(Path.of(indexFile), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static String encode(String segment) {
        return UriUtils.encodePathSegment(segment, StandardCharsets.UTF_8);
    }

    // 사이트맵 경로의 마지막 조각만 인코딩한다
    private static String encodePath(String path) {
        int slash = path.lastIndexOf('/');
        return path.substring(0, slash + 1) + encode(path.substring(slash + 1));
    }

    private static String esc(String s) {
        return HtmlUtils.htmlEscape(s == null ? "" : s, "UTF-8");
    }
}
