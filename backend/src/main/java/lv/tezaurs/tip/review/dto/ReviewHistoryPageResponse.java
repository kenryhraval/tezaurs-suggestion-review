package lv.tezaurs.tip.review.dto;

import java.time.Instant;
import java.util.List;
import lombok.Builder;
import lv.tezaurs.tip.review.entity.ReviewHistory;
import lv.tezaurs.tip.review.entity.ReviewStage;
import lv.tezaurs.tip.review.entity.ReviewStatus;
import lv.tezaurs.tip.review.entity.ReviewSuggestionAction;
import lv.tezaurs.tip.review.entity.ReviewType;
import org.springframework.data.domain.Slice;

public record ReviewHistoryPageResponse(List<Item> items, Long nextBefore) {

    public static ReviewHistoryPageResponse from(Slice<ReviewHistory> history) {
        List<Item> items = history.map(Item::from).getContent();
        Long nextBefore = history.hasNext() ? items.getLast().id() : null;
        return new ReviewHistoryPageResponse(items, nextBefore);
    }

    @Builder
    public record Item(
            long id,
            String changedBy,
            Instant changedAt,
            ReviewStatus previousStatus,
            ReviewStatus newStatus,
            ReviewStage previousStage,
            ReviewStage newStage,
            ReviewType previousType,
            ReviewType newType,
            String previousAssignee,
            String newAssignee,
            String previousTitle,
            String newTitle,
            SuggestionChange suggestionChange) {

        static Item from(ReviewHistory history) {
            SuggestionChange suggestion = history.getSuggestionAction() == null ? null : new SuggestionChange(
                    history.getSuggestionAction(), history.getSuggestionTerm(), history.getSuggestionSubmittedAt(),
                    history.getRelatedReviewPublicId(), history.getRelatedReviewTerm(), history.getSenseGloss());

            return Item.builder()
                    .id(history.getId())
                    .changedBy(history.getChangedBy())
                    .changedAt(history.getChangedAt())
                    .previousStatus(history.getPreviousStatus())
                    .newStatus(history.getNewStatus())
                    .previousStage(history.getPreviousStage())
                    .newStage(history.getNewStage())
                    .previousType(history.getPreviousType())
                    .newType(history.getNewType())
                    .previousAssignee(history.getPreviousAssignee())
                    .newAssignee(history.getNewAssignee())
                    .previousTitle(history.getPreviousTitle())
                    .newTitle(history.getNewTitle())
                    .suggestionChange(suggestion)
                    .build();
        }
    }

    public record SuggestionChange(
            ReviewSuggestionAction action,
            String submittedTerm,
            Instant submittedAt,
            String relatedReviewPublicId,
            String relatedReviewTerm,
            String senseGloss) {
    }
}
