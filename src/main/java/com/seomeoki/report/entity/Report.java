package com.seomeoki.report.entity;

import com.seomeoki.report.ReportAction;
import com.seomeoki.report.ReportReason;
import com.seomeoki.report.ReportStatus;
import com.seomeoki.report.ReportTargetType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;

@Entity
@Table(name = "reports")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Report {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private Long reporterId;

    @Enumerated(EnumType.STRING)
    private ReportTargetType targetType;

    private Long targetId;

    @Enumerated(EnumType.STRING)
    private ReportReason reason;

    private String detail;

    @Enumerated(EnumType.STRING)
    private ReportStatus status;

    private Long handledBy;

    @Enumerated(EnumType.STRING)
    private ReportAction action;

    private String actionReason;

    private Instant handledAt;

    @CreationTimestamp
    @Column(updatable = false)
    private Instant createdAt;

    public static Report of(Long reporterId, ReportTargetType targetType, Long targetId, ReportReason reason,
            String detail) {
        Report r = new Report();
        r.reporterId = reporterId;
        r.targetType = targetType;
        r.targetId = targetId;
        r.reason = reason;
        r.detail = detail;
        r.status = ReportStatus.PENDING;
        return r;
    }

    public boolean isPending() {
        return status == ReportStatus.PENDING;
    }
}
