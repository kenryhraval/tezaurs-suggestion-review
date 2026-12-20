package lv.tezaurs.tip.lexeme.controller;

import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lv.tezaurs.tip.common.web.ProxyUsernameResolver;
import lv.tezaurs.tip.lexeme.dto.LexemeResponse;
import lv.tezaurs.tip.lexeme.dto.SaveLexemeRequest;
import lv.tezaurs.tip.lexeme.service.LexemeService;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/reviews/{reviewId}/entry/lexemes")
@RequiredArgsConstructor
public class LexemeController {
    private final LexemeService lexemeService;
    private final ProxyUsernameResolver proxyUsernameResolver;

    @PostMapping
    LexemeResponse create(
            @PathVariable UUID reviewId,
            @Valid @RequestBody SaveLexemeRequest request,
            @RequestHeader(HttpHeaders.AUTHORIZATION) String authorization) {
        String username = proxyUsernameResolver.requireUsername(authorization);
        return lexemeService.create(reviewId, request, username);
    }

    @PutMapping("/{lexemeId}")
    LexemeResponse update(
            @PathVariable UUID reviewId,
            @PathVariable UUID lexemeId,
            @Valid @RequestBody SaveLexemeRequest request,
            @RequestHeader(HttpHeaders.AUTHORIZATION) String authorization) {
        String username = proxyUsernameResolver.requireUsername(authorization);
        return lexemeService.update(reviewId, lexemeId, request, username);
    }

    @DeleteMapping("/{lexemeId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(
            @PathVariable UUID reviewId,
            @PathVariable UUID lexemeId,
            @RequestHeader(HttpHeaders.AUTHORIZATION) String authorization) {
        String username = proxyUsernameResolver.requireUsername(authorization);
        lexemeService.delete(reviewId, lexemeId, username);
    }
}
