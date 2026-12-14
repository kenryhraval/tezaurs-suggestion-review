package lv.tezaurs.tip.user.controller;

import lombok.RequiredArgsConstructor;
import lv.tezaurs.tip.user.dto.CurrentUserResponse;
import lv.tezaurs.tip.user.service.CurrentUserService;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class CurrentUserController {
    private final CurrentUserService currentUserService;

    @GetMapping("/api/me")
    ResponseEntity<CurrentUserResponse> currentUser(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization) {
        return currentUserService.usernameFrom(authorization)
                .map(username -> ResponseEntity.ok(new CurrentUserResponse(username)))
                .orElseGet(() -> ResponseEntity.status(HttpStatus.UNAUTHORIZED).build());
    }
}
