package com.seomeoki.file.controller;

import com.seomeoki.auth.LoginUser;
import com.seomeoki.file.dto.PresignRequest;
import com.seomeoki.file.dto.PresignResponse;
import com.seomeoki.file.service.FileService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/files")
@RequiredArgsConstructor
public class FileController {

    private final FileService fileService;

    @PostMapping("/presign")
    public PresignResponse presign(@AuthenticationPrincipal LoginUser loginUser, @Valid @RequestBody PresignRequest req) {
        return fileService.presignImage(loginUser.id(), req);
    }
}
