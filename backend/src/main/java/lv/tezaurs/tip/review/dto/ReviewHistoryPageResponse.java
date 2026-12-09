package lv.tezaurs.tip.review.dto;

import java.time.Instant;
import java.util.List;
import lombok.Builder;
import lv.tezaurs.tip.review.entity.ReviewHistory;
import lv.tezaurs.tip.review.entity.ReviewHistoryChanges;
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
            ReviewHistoryChanges changes = history.getChanges();
            var suggestion = changes.suggestion();
            var title = changes.title();

            return Item.builder()
                    .id(history.getId())
                    .changedBy(history.getChangedBy())
                    .changedAt(history.getChangedAt())
                    .previousStatus(changes.previous().status())
                    .newStatus(changes.current().status())
                    .previousStage(changes.previous().stage())
                    .newStage(changes.current().stage())
                    .previousType(changes.previous().type())
                    .newType(changes.current().type())
                    .previousAssignee(changes.previous().assignee())
                    .newAssignee(changes.current().assignee())
                    .previousTitle(title == null ? null : title.previous())
                    .newTitle(title == null ? null : title.current())
                    .suggestionChange(suggestion == null ? null : new SuggestionChange(
                            suggestion.action(), suggestion.submittedTerm(), suggestion.submittedAt(),
                            suggestion.relatedReviewPublicId(), suggestion.relatedReviewTerm(), suggestion.senseGloss()))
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
