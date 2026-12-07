package lv.tezaurs.tip.review.dto;

import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import lv.tezaurs.tip.review.entity.Review;
import lv.tezaurs.tip.review.entity.ReviewStatus;
import lv.tezaurs.tip.review.entity.ReviewSuggestion;
import lv.tezaurs.tip.suggestion.entity.IncubatorSuggestion;

public record DuplicateReviewCandidateResponse(
        UUID id,
        String publicId,
        String reviewedTerm,
        ReviewStatus status,
        boolean canBeMergeSource,
        long sourceCount,
        List<String> suggestedMeanings) {

    public static DuplicateReviewCandidateResponse from(Review review, boolean canBeMergeSource) {
        List<String> suggestedMeanings = review.getSuggestions().stream()
                .map(ReviewSuggestion::getSourceSuggestion)
                .sorted(Comparator.comparing(IncubatorSuggestion::getId))
                .map(IncubatorSuggestion::getGloss)
                .filter(Objects::nonNull)
                .toList();

        return new DuplicateReviewCandidateResponse(
                review.getId(), review.getPublicId(), review.getReviewedTerm(),
                review.getStatus(), canBeMergeSource, review.getSuggestions().size(), suggestedMeanings);
    }
}
