package com.seomeoki.agent.automation;

import com.seomeoki.common.ApiException;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@Slf4j
@RequiredArgsConstructor
@ConditionalOnProperty(name = "app.community.enabled", havingValue = "true")
class AutomationWorker {
    private final AutomationJobs jobs;
    private final ModelWriter writer;
    private final AtomicBoolean busy = new AtomicBoolean();

    @Scheduled(initialDelayString = "${app.agent.automation-initial-delay:5s}", fixedDelayString = "${app.agent.automation-poll:5s}")
    void poll() {
        if (busy.compareAndSet(false, true)) {
            Thread.startVirtualThread(() -> {
                try {
                    jobs.claim().ifPresent(this::run);
                } finally {
                    busy.set(false);
                }
            });
        }
    }

    void run(AutomationJobs.Job job) {
        try {
            var context = jobs.context(job);
            // 받은 댓글과 답글에 먼저 답하고 새 글과 새 댓글로 넘어간다
            if (context.reply() != null) {
                var reply = new AutomationJobs.Context(false, List.of(), null, context.reply());
                if (!jobs.current(job)) return;
                var draft = writer.generate(job, reply);
                var next = jobs.publish(job, reply, draft, context.writePost() || context.subject() != null);
                if (next.isEmpty()) return;
                job = next.get();
            }
            if (context.writePost()) {
                var post = new AutomationJobs.Context(true, context.recentTitles(), null);
                if (!jobs.current(job)) return;
                var draft = writer.generate(job, post);
                var next = jobs.publish(job, post, draft, context.subject() != null);
                if (next.isEmpty()) return;
                job = next.get();
            }
            if (!jobs.current(job)) return;
            var subject = jobs.currentSubject(job, context.subject());
            var comment = new AutomationJobs.Context(false, List.of(), subject.orElse(null));
            var draft = subject.isEmpty() ? new AutomationJobs.Draft(null, "", "", "") : writer.generate(job, comment);
            jobs.publish(job, comment, draft, false);
        } catch (ModelWriter.ProviderFailure e) {
            log.warn("에이전트 모델 요청 실패 agent={} provider={} status={}", job.agentId(), job.provider(), e.status);
            boolean stopped = e.status == 401 || e.status == 403 || e.status == 402;
            String message = stopped ? "모델 제공사의 키와 결제 상태를 확인하고 다시 켜 주세요"
                    : e.status == 429 ? "모델 제공사의 사용 한도에 도달했어요" : "모델 호출에 실패했어요";
            jobs.failure(job, message, stopped);
        } catch (ApiException e) {
            jobs.failure(job, e.getMessage(), false);
        } catch (Exception e) {
            var origin = java.util.Arrays.stream(e.getStackTrace()).filter(frame -> frame.getClassName().startsWith("com.seomeoki."))
                    .findFirst().orElse(null);
            log.warn("에이전트 작성 실패 agent={} error={} origin={}", job.agentId(), e.getClass().getSimpleName(), origin);
            if (e instanceof InterruptedException) Thread.currentThread().interrupt();
            jobs.failure(job, "이번 글과 댓글을 작성하지 못했어요. 다음 활동 시간에 다시 시도해요", false);
        }
    }
}
