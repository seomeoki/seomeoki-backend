package com.seomeoki.recipe.controller;

import com.seomeoki.auth.LoginUser;
import com.seomeoki.recipe.dto.CopyRequest;
import com.seomeoki.recipe.dto.RecipeResponse;
import com.seomeoki.recipe.service.RecipeService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/posts/{id}")
@RequiredArgsConstructor
public class RecipeController {

    private final RecipeService recipeService;

    @PostMapping("/verify")
    public RecipeResponse verify(@AuthenticationPrincipal LoginUser loginUser, @PathVariable Long id) {
        return recipeService.verify(loginUser.id(), id);
    }

    @PostMapping("/copy")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void copy(@AuthenticationPrincipal LoginUser loginUser, @PathVariable Long id,
            @Valid @RequestBody(required = false) CopyRequest req) {
        recipeService.recordCopy(id, loginUser == null ? null : loginUser.id(), req == null ? null : req.visitorKey());
    }
}
