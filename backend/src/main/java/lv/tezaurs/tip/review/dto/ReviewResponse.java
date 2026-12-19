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
        boolean canDetachSuggestion,
        boolean canEdit,
        boolean canDecide,
        boolean canMergeIntoReview,
        List<ReviewStatus> availableStatusActions,
        ReviewStage stage,
        String assignee,
        boolean editingLocked,
        ReviewType type,
        Integer matchedEntryId,
        Boolean meaningAlreadyExists,
        UsageDecision usageDecision,
        String completionNote,
        Instant createdAt,
        List<ReviewSuggestionResponse> sources) {

    public static ReviewResponse from(Review review, List<ReviewStatus> availableStatusActions,
            boolean canDetachSuggestion, boolean canEdit, boolean canDecide, boolean canMergeIntoReview) {
        List<ReviewSuggestionResponse> suggestions = review.getSuggestions().stream()
                .sorted(Comparator.comparingInt(link -> link.getSourceSuggestion().getId()))
                .map(ReviewSuggestionResponse::from)
                .toList();

        return ReviewResponse.builder()
                .id(review.getId())
                .publicId(review.getPublicId())
                .reviewedTerm(review.getReviewedTerm())
                .status(review.getStatus())
                .canDetachSuggestion(canDetachSuggestion)
                .canEdit(canEdit)
                .canDecide(canDecide)
                .canMergeIntoReview(canMergeIntoReview)
                .availableStatusActions(availableStatusActions)
                .stage(review.getStage())
                .assignee(review.getAssignee())
                .editingLocked(review.isEditingLocked())
                .type(review.getType())
                .matchedEntryId(review.getMatchedEntryId())
                .meaningAlreadyExists(review.getMeaningAlreadyExists())
                .usageDecision(review.getUsageDecision())
                .completionNote(review.getCompletionNote())
                .createdAt(review.getCreatedAt())
                .sources(suggestions)
                .build();
    }
}
