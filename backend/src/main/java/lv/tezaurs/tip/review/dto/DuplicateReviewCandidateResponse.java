package lv.tezaurs.tip.review.dto;

import java.util.UUID;
import lv.tezaurs.tip.review.entity.Review;
import lv.tezaurs.tip.review.entity.ReviewStatus;

public record DuplicateReviewCandidateResponse(
        UUID id,
        String publicId,
        String reviewedTerm,
        ReviewStatus status,
        boolean canBeMergeSource,
        long sourceCount) {

    public static DuplicateReviewCandidateResponse from(Review review, boolean canBeMergeSource, long sourceCount) {
        return new DuplicateReviewCandidateResponse(
                review.getId(), review.getPublicId(), review.getReviewedTerm(),
                review.getStatus(), canBeMergeSource, sourceCount);
    }
}
