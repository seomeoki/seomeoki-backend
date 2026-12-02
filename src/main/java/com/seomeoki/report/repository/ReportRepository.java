package com.seomeoki.report.repository;

import com.seomeoki.report.ReportStatus;
import com.seomeoki.report.ReportTargetType;
import com.seomeoki.report.entity.Report;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ReportRepository extends JpaRepository<Report, Long> {

    boolean existsByReporterIdAndTargetTypeAndTargetIdAndStatus(Long reporterId, ReportTargetType targetType,
            Long targetId, ReportStatus status);
}
