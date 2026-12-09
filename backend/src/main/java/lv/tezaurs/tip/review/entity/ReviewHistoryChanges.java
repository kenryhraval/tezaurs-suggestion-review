package lv.tezaurs.tip.review.entity;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.time.Instant;

@JsonIgnoreProperties(ignoreUnknown = true)
public record ReviewHistoryChanges(
        ReviewWorkflowState previous,
        ReviewWorkflowState current,
        TitleChange title,
        SuggestionChange suggestion) {

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record TitleChange(String previous, String current) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record SuggestionChange(
            ReviewSuggestionAction action,
            Integer suggestionId,
            String submittedTerm,
            Instant submittedAt,
            String relatedReviewPublicId,
            String relatedReviewTerm,
            String senseGloss) {
    }
}
