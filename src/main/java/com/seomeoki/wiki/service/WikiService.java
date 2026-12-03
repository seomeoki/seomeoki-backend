package com.seomeoki.wiki.service;

import com.seomeoki.common.ApiException;
import com.seomeoki.common.CursorPage;
import com.seomeoki.common.SecretScanner;
import com.seomeoki.post.dto.PostSummaryResponse;
import com.seomeoki.post.service.PostService;
import com.seomeoki.report.service.NewMemberLimitService;
import com.seomeoki.wiki.WikiKind;
import com.seomeoki.wiki.dto.RevisionResponse;
import com.seomeoki.wiki.dto.WikiCreateRequest;
import com.seomeoki.wiki.dto.WikiDocumentResponse;
import com.seomeoki.wiki.dto.WikiEditRequest;
import com.seomeoki.wiki.dto.WikiRevertRequest;
import com.seomeoki.wiki.dto.WikiSummaryResponse;
import com.seomeoki.wiki.entity.WikiDocument;
import com.seomeoki.wiki.entity.WikiRevision;
import com.seomeoki.wiki.repository.WikiDocumentRepository;
import com.seomeoki.wiki.repository.WikiQueryRepository;
import com.seomeoki.wiki.repository.WikiRevisionRepository;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class WikiService {

    private static final Set<String> RESERVED_SLUGS = Set.of("new", "recent");

    private final WikiDocumentRepository documentRepository;
    private final WikiRevisionRepository revisionRepository;
    private final WikiQueryRepository queryRepository;
    private final PostService postService;
    private final NewMemberLimitService newMemberLimitService;

    public WikiService(WikiDocumentRepository documentRepository, WikiRevisionRepository revisionRepository,
            WikiQueryRepository queryRepository, PostService postService, NewMemberLimitService newMemberLimitService) {
        this.documentRepository = documentRepository;
        this.revisionRepository = revisionRepository;
        this.queryRepository = queryRepository;
        this.postService = postService;
        this.newMemberLimitService = newMemberLimitService;
    }

    // 제목의 공백을 하이픈으로 바꾸고 영문은 소문자로 둔다
    static String slugOf(String title) {
        return title.trim().replaceAll("\\s+", "-").toLowerCase(Locale.ROOT);
    }

    @Transactional
    public WikiDocumentResponse create(Long editorId, WikiCreateRequest req) {
        scan(req.body(), req.summary(), Boolean.TRUE.equals(req.confirm()));
        newMemberLimitService.checkLinksAllowed(editorId, req.body());
        String slug = availableSlug(slugOf(req.title()));
        WikiDocument doc;
        try {
            doc = documentRepository.saveAndFlush(WikiDocument.create(slug, req.title().trim(), req.kind()));
        } catch (DataIntegrityViolationException e) {
            throw new WikiSlugTakenException(slug);
        }
        revisionRepository.save(WikiRevision.of(doc.getId(), editorId, doc.nextRevision(), req.body(),
                req.summary(), null));
        return get(slug);
    }

    private String availableSlug(String requested) {
        String prefix = requested.split("-", 2)[0];
        if (RESERVED_SLUGS.contains(prefix)) {
            queryRepository.lockReservedSlug(prefix);
        }
        if (!RESERVED_SLUGS.contains(requested)) {
            if (documentRepository.existsBySlug(requested)) {
                throw new WikiSlugTakenException(requested);
            }
            return requested;
        }
        Optional<WikiDocument> existing = documentRepository.findByTitleIgnoreCase(requested);
        if (existing.isPresent()) {
            throw new WikiSlugTakenException(existing.get().getSlug());
        }
        int suffix = 1;
        String candidate = requested + "-" + suffix;
        while (documentRepository.existsBySlug(candidate)) {
            suffix++;
            candidate = requested + "-" + suffix;
        }
        return candidate;
    }

    @Transactional(readOnly = true)
    public WikiDocumentResponse get(String slug) {
        WikiDocument doc = find(slug);
        RevisionResponse current = revision(doc, doc.getCurrentRevisionNo());
        return new WikiDocumentResponse(doc.getId(), doc.getSlug(), doc.getTitle(), doc.getKind(), doc.isLocked(),
                doc.getCurrentRevisionNo(), current.body(), current.editor(), doc.getUpdatedAt(),
                queryRepository.findSources(doc.getId()));
    }

    @Transactional
    public WikiDocumentResponse edit(Long editorId, boolean admin, String slug, WikiEditRequest req) {
        scan(req.body(), req.summary(), Boolean.TRUE.equals(req.confirm()));
        WikiDocument doc = lockForWrite(slug, admin, req.baseRevisionNo());
        newMemberLimitService.checkLinksAllowed(editorId, req.body());
        revisionRepository.save(WikiRevision.of(doc.getId(), editorId, doc.nextRevision(), req.body(),
                req.summary(), null));
        return get(slug);
    }

    // 지정한 판의 본문으로 새 판을 만든다
    @Transactional
    public WikiDocumentResponse revert(Long editorId, boolean admin, String slug, WikiRevertRequest req) {
        WikiDocument doc = lockForWrite(slug, admin, req.baseRevisionNo());
        if (req.revisionNo() >= doc.getCurrentRevisionNo()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "WIKI_REVERT_INVALID", "이전 판으로만 되돌릴 수 있습니다");
        }
        WikiRevision target = revisionRepository.findByDocumentIdAndRevisionNo(doc.getId(), req.revisionNo())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "WIKI_REVISION_NOT_FOUND", "판을 찾을 수 없습니다"));
        newMemberLimitService.checkLinksAllowed(editorId, target.getBody());
        revisionRepository.save(WikiRevision.of(doc.getId(), editorId, doc.nextRevision(), target.getBody(),
                req.revisionNo() + "판으로 되돌림", req.revisionNo()));
        return get(slug);
    }

    @Transactional(readOnly = true)
    public CursorPage<WikiSummaryResponse> list(WikiKind kind, Long cursor, int size) {
        List<WikiSummaryResponse> fetched = queryRepository.findDocuments(kind,
                cursor == null ? Long.MAX_VALUE : cursor, size + 1);
        return CursorPage.of(fetched, size, d -> String.valueOf(d.id()));
    }

    @Transactional(readOnly = true)
    public CursorPage<RevisionResponse> recent(Long cursor, int size) {
        List<RevisionResponse> fetched = queryRepository.findRecentRevisions(
                cursor == null ? Long.MAX_VALUE : cursor, size + 1);
        return CursorPage.of(fetched, size, r -> String.valueOf(r.id()));
    }

    @Transactional(readOnly = true)
    public List<PostSummaryResponse> relatedPosts(String slug) {
        WikiDocument doc = find(slug);
        return postService.summaries(queryRepository.findRelatedPostIds(doc.getId(), doc.getTitle()));
    }

    @Transactional(readOnly = true)
    public CursorPage<RevisionResponse> revisions(String slug, Integer cursor, int size) {
        List<RevisionResponse> fetched = queryRepository.findRevisions(find(slug).getId(),
                cursor == null ? Integer.MAX_VALUE : cursor, size + 1);
        return CursorPage.of(fetched, size, r -> String.valueOf(r.revisionNo()));
    }

    @Transactional(readOnly = true)
    public RevisionResponse revision(String slug, int revisionNo) {
        return revision(find(slug), revisionNo);
    }

    @Transactional
    public void addSource(boolean admin, String slug, Long postId) {
        WikiDocument doc = writable(find(slug), admin);
        if (!queryRepository.isLinkablePost(postId)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "WIKI_SOURCE_INVALID",
                    "게시 중인 레시피나 질문만 근거 글로 연결할 수 있습니다");
        }
        queryRepository.addSource(doc.getId(), postId);
    }

    @Transactional
    public void removeSource(boolean admin, String slug, Long postId) {
        queryRepository.removeSource(writable(find(slug), admin).getId(), postId);
    }

    @Transactional(readOnly = true)
    public List<WikiSummaryResponse> bySourcePost(Long postId) {
        return queryRepository.findBySourcePost(postId);
    }

    // 주제별 공간의 관련 위키 문서. 위키에는 주제가 없어 근거 글의 주제로 묶는다
    @Transactional(readOnly = true)
    public List<WikiSummaryResponse> recentByTopic(Long topicId, int limit) {
        return queryRepository.findByTopic(topicId, limit);
    }

    // 위키 댓글이 슬러그를 문서 id로 바꿀 때 쓴다
    @Transactional(readOnly = true)
    public Long getDocumentId(String slug) {
        return find(slug).getId();
    }

    // 신고 대상 확인용
    @Transactional(readOnly = true)
    public boolean exists(Long id) {
        return documentRepository.existsById(id);
    }

    // 운영 API에서 호출한다
    @Transactional
    public void setLocked(String slug, boolean locked) {
        find(slug).lock(locked);
    }

    private WikiDocument lockForWrite(String slug, boolean admin, int baseRevisionNo) {
        WikiDocument doc = writable(documentRepository.findBySlugForUpdate(slug).orElseThrow(WikiService::notFound),
                admin);
        if (doc.getCurrentRevisionNo() != baseRevisionNo) {
            throw new WikiConflictException(revision(doc, doc.getCurrentRevisionNo()));
        }
        return doc;
    }

    private static WikiDocument writable(WikiDocument doc, boolean admin) {
        if (doc.isLocked() && !admin) {
            throw new ApiException(HttpStatus.FORBIDDEN, "WIKI_LOCKED", "잠긴 문서는 운영자만 수정할 수 있습니다");
        }
        return doc;
    }

    private RevisionResponse revision(WikiDocument doc, int revisionNo) {
        return queryRepository.findRevision(doc.getId(), revisionNo)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "WIKI_REVISION_NOT_FOUND", "판을 찾을 수 없습니다"));
    }

    private WikiDocument find(String slug) {
        return documentRepository.findBySlug(slug).orElseThrow(WikiService::notFound);
    }

    private static ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "WIKI_NOT_FOUND", "문서를 찾을 수 없습니다");
    }

    private static void scan(String body, String summary, boolean confirm) {
        Map<String, String> fields = new HashMap<>();
        fields.put("body", body);
        fields.put("summary", summary);
        SecretScanner.check(fields, confirm);
    }
}
