package lv.tezaurs.tip.review.dto;

import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import lombok.Builder;
import lv.tezaurs.tip.review.entity.Review;
import lv.tezaurs.tip.review.entity.ReviewStatus;
import lv.tezaurs.tip.review.entity.ReviewStage;
import lv.tezaurs.tip.review.entity.ReviewType;
import lv.tezaurs.tip.review.entity.UsageDecision;

@Builder
public record ReviewResponse(
        UUID id,
        String publicId,
        String reviewedTerm,
        ReviewStatus status,
        boolean canBeMergeSource,
        List<ReviewStatus> availableStatusActions,
        ReviewStage stage,
        String lastStatusChangedBy,
        String assignee,
        boolean editingLocked,
        ReviewType type,
        Integer matchedEntryId,
        Boolean meaningAlreadyExists,
        UsageDecision usageDecision,
        String usageNote,
        Instant createdAt,
        List<ReviewSuggestionResponse> sources) {

    public static ReviewResponse from(Review review, List<ReviewStatus> availableStatusActions, boolean canBeMergeSource) {
        List<ReviewSuggestionResponse> suggestions = review.getSuggestions().stream()
                .sorted(Comparator.comparingInt(link -> link.getSourceSuggestion().getId()))
                .map(ReviewSuggestionResponse::from)
                .toList();

        return ReviewResponse.builder()
                .id(review.getId())
                .publicId(review.getPublicId())
                .reviewedTerm(review.getReviewedTerm())
                .status(review.getStatus())
                .canBeMergeSource(canBeMergeSource)
                .availableStatusActions(availableStatusActions)
                .stage(review.getStage())
                .lastStatusChangedBy(review.getLastStatusChangedBy())
                .assignee(review.getAssignee())
                .editingLocked(review.isEditingLocked())
                .type(review.getType())
                .matchedEntryId(review.getMatchedEntryId())
                .meaningAlreadyExists(review.getMeaningAlreadyExists())
                .usageDecision(review.getUsageDecision())
                .usageNote(review.getUsageNote())
                .createdAt(review.getCreatedAt())
                .sources(suggestions)
                .build();
    }
}
