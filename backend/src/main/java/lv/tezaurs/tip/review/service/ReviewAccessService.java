package lv.tezaurs.tip.review.service;

import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lv.tezaurs.tip.common.error.ConflictException;
import lv.tezaurs.tip.common.error.NotFoundException;
import lv.tezaurs.tip.review.entity.Review;
import lv.tezaurs.tip.review.entity.ReviewAction;
import lv.tezaurs.tip.review.entity.ReviewStatus;
import lv.tezaurs.tip.review.repository.ReviewRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class ReviewAccessService {
    private static final String NOT_ALLOWED = "Šī darbība pašreizējā stāvoklī nav atļauta.";

    private final ReviewRepository reviewRepository;

    // Review lookup. Both methods throw if the review is missing.

    public Review getReview(UUID reviewId) {
        return reviewRepository.findById(reviewId).orElseThrow(() -> reviewNotFound(reviewId));
    }

    /**
     * Acquires the database row lock for the caller's transaction.
     * Check the operation's permissions on the returned review before writing.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public Review getAndLockReview(UUID reviewId) {
        return reviewRepository.findLockedById(reviewId).orElseThrow(() -> reviewNotFound(reviewId));
    }

    // Actions. ReviewAction lists where each action is available; one check serves both the API and the UI.

    public void require(Review review, String username, ReviewAction action) {
        String reason = denialReason(review, username, action);
        if (reason != null) {
            throw new ConflictException(reason);
        }
    }

    public boolean isAllowed(Review review, String username, ReviewAction action) {
        return denialReason(review, username, action) == null;
    }

    public List<ReviewAction> allowedActions(Review review, String username) {
        return Arrays.stream(ReviewAction.values())
                .filter(action -> isAllowed(review, username, action))
                .toList();
    }

    // Returns why the action is not allowed, or null if it is.
    private String denialReason(Review review, String username, ReviewAction action) {
        if (username == null) {
            return "Lai veiktu šo darbību, jāpiesakās.";
        }
        if (!action.getStatuses().contains(review.getStatus())) {
            return NOT_ALLOWED;
        }
        if (review.getStatus() != ReviewStatus.IN_PROGRESS) {
            return null;
        }

        boolean assignee = username.equals(review.getAssignee());
        if (action.getActor() == ReviewAction.Actor.ASSIGNEE && !assignee) {
            return "Šo darbību var veikt tikai atbildīgais valodnieks.";
        }
        if (action.getActor() == ReviewAction.Actor.EDITOR && review.isEditingLocked() && !assignee) {
            return "Perēkli var labot tikai valodnieks, kurš to bloķējis.";
        }
        if (!action.getStages().contains(review.getStage())) {
            return NOT_ALLOWED;
        }
        return null;
    }

    private NotFoundException reviewNotFound(UUID reviewId) {
        return new NotFoundException("Perēklis “" + reviewId + "” netika atrasts.");
    }
}
