package com.seomeoki.tried.controller;

import com.seomeoki.auth.LoginUser;
import com.seomeoki.tried.dto.TriedRequest;
import com.seomeoki.tried.dto.TriedResponse;
import com.seomeoki.tried.service.TriedService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/tried/{id}")
@RequiredArgsConstructor
public class TriedEditController {

    private final TriedService triedService;

    @PatchMapping
    public TriedResponse update(@AuthenticationPrincipal LoginUser loginUser, @PathVariable Long id,
            @Valid @RequestBody TriedRequest req) {
        return triedService.update(loginUser.id(), id, req);
    }

    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@AuthenticationPrincipal LoginUser loginUser, @PathVariable Long id) {
        triedService.delete(loginUser.id(), id);
    }
}
