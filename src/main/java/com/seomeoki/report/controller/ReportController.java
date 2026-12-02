package com.seomeoki.report.controller;

import com.seomeoki.auth.LoginUser;
import com.seomeoki.report.dto.ReportCreateRequest;
import com.seomeoki.report.dto.ReportCreatedResponse;
import com.seomeoki.report.service.ReportService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/reports")
public class ReportController {

    private final ReportService reportService;

    public ReportController(ReportService reportService) {
        this.reportService = reportService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ReportCreatedResponse create(@AuthenticationPrincipal LoginUser loginUser,
            @Valid @RequestBody ReportCreateRequest req) {
        return new ReportCreatedResponse(reportService.create(loginUser.id(), req));
    }
}
