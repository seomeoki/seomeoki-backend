package com.seomeoki.file.controller;

import com.seomeoki.auth.LoginUser;
import com.seomeoki.file.dto.PresignRequest;
import com.seomeoki.file.dto.PresignResponse;
import com.seomeoki.file.service.FileService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.io.IOException;
import java.util.HashMap;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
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
    public PresignResponse presign(@AuthenticationPrincipal LoginUser loginUser, @Valid @RequestBody PresignRequest req,
            HttpServletRequest request) {
        PresignResponse result = fileService.presignImage(loginUser.id(), req);
        var headers = new HashMap<>(result.headers());
        String csrf = request.getHeader("X-XSRF-TOKEN");
        if (csrf != null) {
            headers.put("X-XSRF-TOKEN", csrf);
        }
        return new PresignResponse(result.uploadUrl(), result.method(), headers, result.fileUrl(), result.expiresAt());
    }

    @PutMapping("/uploads/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void upload(@AuthenticationPrincipal LoginUser user, @PathVariable UUID id,
            HttpServletRequest request) throws IOException {
        fileService.upload(user.id(), id, request.getContentType(), request.getInputStream());
    }
}
