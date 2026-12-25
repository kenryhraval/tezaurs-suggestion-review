package lv.tezaurs.tip.review.controller;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lv.tezaurs.tip.common.web.ProxyUsernameResolver;
import lv.tezaurs.tip.common.web.SliceResponse;
import lv.tezaurs.tip.review.dto.CompletionRequest;
import lv.tezaurs.tip.review.dto.MeaningDecisionRequest;
import lv.tezaurs.tip.review.dto.ReviewHistoryItemResponse;
import lv.tezaurs.tip.review.dto.ReviewPageResponse;
import lv.tezaurs.tip.review.dto.ReviewResponse;
import lv.tezaurs.tip.review.dto.ReviewSort;
import lv.tezaurs.tip.review.dto.DuplicateReviewCandidateResponse;
import lv.tezaurs.tip.review.dto.UpdateReviewLockRequest;
import lv.tezaurs.tip.review.dto.UpdateReviewTitleRequest;
import lv.tezaurs.tip.review.dto.UpdateReviewTypeRequest;
import lv.tezaurs.tip.review.dto.UsageDecisionRequest;
import lv.tezaurs.tip.review.entity.ReviewStatus;
import lv.tezaurs.tip.review.entity.ReviewType;
import lv.tezaurs.tip.review.service.ReviewHistoryService;
import lv.tezaurs.tip.review.service.ReviewService;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/reviews")
@RequiredArgsConstructor
public class ReviewController {
    private final ReviewService reviewService;
    private final ReviewHistoryService reviewHistoryService;
    private final ProxyUsernameResolver proxyUsernameResolver;

    @GetMapping
    ReviewPageResponse list(
            @RequestParam(required = false) ReviewStatus status,
            @RequestParam(required = false) List<ReviewType> types,
            @RequestParam(required = false) String assignee,
            @RequestParam(defaultValue = "") String query,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
            @RequestParam(defaultValue = "NEWEST") ReviewSort sort) {
        return reviewService.list(status, types, assignee, query, page, size, sort);
    }

    @GetMapping("/assignees")
    List<String> listAssignees() {
        return reviewService.listAssignees();
    }

    @GetMapping("/by-public-id/{publicId}")
    ReviewResponse findByPublicId(
            @PathVariable @Pattern(regexp = "[a-z0-9]{6,}") String publicId,
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization) {
        String username = proxyUsernameResolver.usernameFrom(authorization).orElse(null);
        return reviewService.findByPublicId(publicId, username);
    }

    @GetMapping("/{reviewId}/history")
    SliceResponse<ReviewHistoryItemResponse> getHistory(
            @PathVariable UUID reviewId, @RequestParam(defaultValue = "0") @Min(0) int page) {
        return reviewHistoryService.getHistory(reviewId, page);
    }

    @PostMapping("/{reviewId}/mark-ready")
    ReviewResponse markReady(
            @PathVariable UUID reviewId,
            @RequestHeader(HttpHeaders.AUTHORIZATION) String authorization) {
        String username = proxyUsernameResolver.requireUsername(authorization);
        return reviewService.markReady(reviewId, username);
    }

    @PostMapping("/{reviewId}/discard")
    ReviewResponse discard(
            @PathVariable UUID reviewId,
            @RequestHeader(HttpHeaders.AUTHORIZATION) String authorization) {
        String username = proxyUsernameResolver.requireUsername(authorization);
        return reviewService.discard(reviewId, username);
    }

    @PostMapping("/{reviewId}/take")
    ReviewResponse take(
            @PathVariable UUID reviewId,
            @RequestHeader(HttpHeaders.AUTHORIZATION) String authorization) {
        String username = proxyUsernameResolver.requireUsername(authorization);
        return reviewService.take(reviewId, username);
    }

    @PostMapping("/{reviewId}/release")
    ReviewResponse release(
            @PathVariable UUID reviewId,
            @RequestHeader(HttpHeaders.AUTHORIZATION) String authorization) {
        String username = proxyUsernameResolver.requireUsername(authorization);
        return reviewService.release(reviewId, username);
    }

    @PostMapping("/{reviewId}/completion")
    ReviewResponse completeReview(
            @PathVariable UUID reviewId,
            @Valid @RequestBody CompletionRequest request,
            @RequestHeader(HttpHeaders.AUTHORIZATION) String authorization) {
        String username = proxyUsernameResolver.requireUsername(authorization);
        return reviewService.completeReview(reviewId, request.status(), request.completionNote(), username);
    }

    @PostMapping("/{reviewId}/lock")
    ReviewResponse changeLock(
            @PathVariable UUID reviewId,
            @Valid @RequestBody UpdateReviewLockRequest request,
            @RequestHeader(HttpHeaders.AUTHORIZATION) String authorization) {
        String username = proxyUsernameResolver.requireUsername(authorization);
        return reviewService.changeLock(reviewId, request.locked(), username);
    }

    @GetMapping("/duplicate-candidates")
    SliceResponse<DuplicateReviewCandidateResponse> findDuplicateCandidates(
            @RequestParam String query, @RequestParam(value = "excludedReviewId", required = false) UUID excludedReviewId,
            @RequestParam(defaultValue = "0") @Min(0) int page) {
        return reviewService.findDuplicateCandidates(query, excludedReviewId, page);
    }

    @PostMapping("/{reviewId}/merge")
    ReviewResponse mergeIntoReview(
            @PathVariable UUID reviewId,
            @Valid @RequestBody @NotEmpty List<@NotNull UUID> sourceReviewIds,
            @RequestHeader(HttpHeaders.AUTHORIZATION) String authorization) {
        String username = proxyUsernameResolver.requireUsername(authorization);
        return reviewService.mergeIntoReview(reviewId, sourceReviewIds, username);
    }

    @PostMapping("/{reviewId}/term-correction")
    ReviewResponse updateTitle(
            @PathVariable UUID reviewId,
            @Valid @RequestBody UpdateReviewTitleRequest request,
            @RequestHeader(HttpHeaders.AUTHORIZATION) String authorization) {
        String username = proxyUsernameResolver.requireUsername(authorization);
        return reviewService.updateTitle(reviewId, request, username);
    }

    @DeleteMapping("/{reviewId}/suggestions/{suggestionId}")
    ReviewResponse moveSuggestionToNewReview(
            @PathVariable UUID reviewId,
            @PathVariable Integer suggestionId,
            @RequestHeader(HttpHeaders.AUTHORIZATION) String authorization) {
        String username = proxyUsernameResolver.requireUsername(authorization);
        return reviewService.moveSuggestionToNewReview(reviewId, suggestionId, username);
    }

    @PostMapping("/{reviewId}/type")
    ReviewResponse changeType(
            @PathVariable UUID reviewId,
            @Valid @RequestBody UpdateReviewTypeRequest request,
            @RequestHeader(HttpHeaders.AUTHORIZATION) String authorization) {
        String username = proxyUsernameResolver.requireUsername(authorization);
        return reviewService.changeType(reviewId, request, username);
    }

    @PostMapping("/{reviewId}/tezaurs-meaning")
    ReviewResponse recordTezaursMeaningCheck(
            @PathVariable UUID reviewId,
            @Valid @RequestBody MeaningDecisionRequest request,
            @RequestHeader(HttpHeaders.AUTHORIZATION) String authorization) {
        String username = proxyUsernameResolver.requireUsername(authorization);
        return reviewService.recordTezaursMeaningCheck(reviewId, request, username);
    }

    @PostMapping("/{reviewId}/usage/decision")
    ReviewResponse recordUsageDecision(
            @PathVariable UUID reviewId,
            @Valid @RequestBody UsageDecisionRequest request,
            @RequestHeader(HttpHeaders.AUTHORIZATION) String authorization) {
        String username = proxyUsernameResolver.requireUsername(authorization);
        return reviewService.recordUsageDecision(reviewId, request, username);
    }

}
