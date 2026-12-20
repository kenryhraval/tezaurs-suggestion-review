package lv.tezaurs.tip.sense.controller;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lv.tezaurs.tip.common.web.ProxyUsernameResolver;
import lv.tezaurs.tip.example.dto.SavedExampleCounts;
import lv.tezaurs.tip.example.dto.SavedExamplePage;
import lv.tezaurs.tip.example.service.ExampleService;
import lv.tezaurs.tip.review.service.ReviewService;
import lv.tezaurs.tip.sense.dto.MergeSenseRequest;
import lv.tezaurs.tip.sense.dto.MoveSenseRequest;
import lv.tezaurs.tip.sense.dto.SaveSenseRequest;
import lv.tezaurs.tip.sense.dto.SenseResponse;
import lv.tezaurs.tip.sense.service.SenseService;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/reviews/{reviewId}/senses")
@RequiredArgsConstructor
public class SenseController {
    private final SenseService senseService;
    private final ExampleService exampleService;
    private final ReviewService reviewService;
    private final ProxyUsernameResolver proxyUsernameResolver;

    @GetMapping
    List<SenseResponse> findAll(@PathVariable UUID reviewId) {
        return senseService.findAllForReview(reviewId);
    }

    @GetMapping("/examples/stats")
    SavedExampleCounts getExampleCountsBySense(@PathVariable UUID reviewId) {
        return exampleService.getExampleCountsBySense(reviewId);
    }

    @GetMapping("/{senseId}/examples")
    SavedExamplePage getSenseExamplesPage(@PathVariable UUID reviewId, @PathVariable UUID senseId,
            @RequestParam(defaultValue = "false") boolean approvedOnly,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
        return exampleService.getSenseExamplesPage(reviewId, senseId, approvedOnly, page, size);
    }

    @PostMapping
    List<SenseResponse> create(
            @PathVariable UUID reviewId,
            @Valid @RequestBody SaveSenseRequest request,
            @RequestHeader(HttpHeaders.AUTHORIZATION) String authorization) {
        String username = proxyUsernameResolver.requireUsername(authorization);
        return senseService.create(reviewId, request, username);
    }

    @PutMapping("/{senseId}")
    List<SenseResponse> update(
            @PathVariable UUID reviewId,
            @PathVariable UUID senseId,
            @Valid @RequestBody SaveSenseRequest request,
            @RequestHeader(HttpHeaders.AUTHORIZATION) String authorization) {
        String username = proxyUsernameResolver.requireUsername(authorization);
        return senseService.update(reviewId, senseId, request, username);
    }

    @PostMapping("/{senseId}/merge")
    List<SenseResponse> merge(
            @PathVariable UUID reviewId,
            @PathVariable UUID senseId,
            @Valid @RequestBody MergeSenseRequest request,
            @RequestHeader(HttpHeaders.AUTHORIZATION) String authorization) {
        String username = proxyUsernameResolver.requireUsername(authorization);
        return senseService.merge(reviewId, senseId, request.targetSenseId(), username);
    }

    @PostMapping("/{senseId}/move")
    List<SenseResponse> move(
            @PathVariable UUID reviewId,
            @PathVariable UUID senseId,
            @Valid @RequestBody MoveSenseRequest request,
            @RequestHeader(HttpHeaders.AUTHORIZATION) String authorization) {
        String username = proxyUsernameResolver.requireUsername(authorization);
        return senseService.move(reviewId, senseId, request.adjacentSenseId(), username);
    }

    @PostMapping("/{senseId}/detach")
    List<SenseResponse> moveToNewReview(
            @PathVariable UUID reviewId,
            @PathVariable UUID senseId,
            @RequestHeader(HttpHeaders.AUTHORIZATION) String authorization) {
        String username = proxyUsernameResolver.requireUsername(authorization);
        return reviewService.moveSenseToNewReview(reviewId, senseId, username);
    }

    @DeleteMapping("/{senseId}")
    List<SenseResponse> delete(
            @PathVariable UUID reviewId,
            @PathVariable UUID senseId,
            @RequestHeader(HttpHeaders.AUTHORIZATION) String authorization) {
        String username = proxyUsernameResolver.requireUsername(authorization);
        return senseService.delete(reviewId, senseId, username);
    }

}
