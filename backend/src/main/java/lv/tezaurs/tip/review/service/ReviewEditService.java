package lv.tezaurs.tip.review.service;

import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lv.tezaurs.tip.auth.service.CurrentUserService;
import lv.tezaurs.tip.common.error.ConflictException;
import lv.tezaurs.tip.common.error.NotFoundException;
import lv.tezaurs.tip.review.entity.Review;
import lv.tezaurs.tip.review.entity.ReviewStage;
import lv.tezaurs.tip.review.entity.ReviewStatus;
import lv.tezaurs.tip.review.entity.ReviewType;
import lv.tezaurs.tip.review.repository.ReviewRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class ReviewEditService {
    private final ReviewRepository reviews;
    private final CurrentUserService currentUser;

    public Review getReview(UUID reviewId) {
        return reviews.findById(reviewId).orElseThrow(() -> reviewNotFound(reviewId));
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public Review getReviewForUpdate(UUID reviewId) {
        return reviews.findLockedById(reviewId).orElseThrow(() -> reviewNotFound(reviewId));
    }

    public String requireEditLockAllowsChanges(Review review, String authorization) {
        String username = currentUser.usernameFrom(authorization).orElse(null);
        if (review.isEditingLocked() && !isAssignee(review, username)) {
            throw new ConflictException("Perēkli var labot tikai redaktors, kurš to slēdzis.");
        }
        return username;
    }

    public void requireInProgress(Review review) {
        if (review.getStatus() != ReviewStatus.IN_PROGRESS) {
            throw new ConflictException("Izmaiņas iespējamas tikai stāvoklī “Apstrādē”.");
        }
    }

    public void requireReviewWithKnownType(UUID reviewId) {
        requireKnownType(getReview(reviewId));
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void lockReviewForExampleEdit(UUID reviewId, String authorization) {
        requireCanEditExamples(getReviewForUpdate(reviewId), authorization);
    }

    public String requireCanEditExamples(Review review, String authorization) {
        return requireCanEditExamplesAndSenses(review, authorization);
    }

    public void requireCanEditSenses(Review review, String authorization) {
        requireCanEditExamplesAndSenses(review, authorization);
    }

    public void requireCanEditEntry(Review review, String authorization) {
        requireEditLockAllowsChanges(review, authorization);
        if (!isInProgressAndDrafting(review) || review.getType() != ReviewType.ENTRY) {
            throw new ConflictException(
                    "Jauna šķirkļa melnrakstu var labot tikai stāvoklī “Apstrādē”, kad vārda lietojums ir apstiprināts.");
        }
    }

    public void requireCanApproveSense(Review review, String authorization) {
        requireCanEditSenses(review, authorization);
        if (!isInProgressAndDrafting(review)) {
            throw new ConflictException("Pirms nozīmes apstiprināšanas apstipriniet vārda lietojumu.");
        }
    }

    public List<ReviewStatus> availableStatusActions(Review review, String authorization) {
        String username = currentUser.usernameFrom(authorization).orElse(null);
        if (username == null) {
            return List.of();
        }

        ReviewStatus status = review.getStatus();
        if (status == ReviewStatus.IN_PROGRESS && review.getAssignee() == null) {
            return List.of(ReviewStatus.IN_PROGRESS);
        }

        return Arrays.stream(ReviewStatus.values())
                .filter(nextStatus -> status.canTransitionTo(nextStatus) && canChangeStatus(review, nextStatus, username))
                .toList();
    }

    public String requireCanChangeStatus(Review review, ReviewStatus nextStatus, String authorization) {
        String username = currentUser.requireUsername(authorization);
        if (!canChangeStatus(review, nextStatus, username)) {
            throw new ConflictException(nextStatus == ReviewStatus.IN_PROGRESS
                    ? "Perēklis jau ir paņemts apstrādē."
                    : "Šo darbību var veikt tikai atbildīgais redaktors.");
        }
        return username;
    }

    public String requireActiveAssignee(Review review, String authorization) {
        requireInProgress(review);
        String username = currentUser.requireUsername(authorization);
        if (!isAssignee(review, username)) {
            throw new ConflictException("Šo darbību var veikt tikai atbildīgais redaktors.");
        }
        return username;
    }

    public Review requireCanRunSenseModel(UUID reviewId, String authorization) {
        Review review = getReview(reviewId);
        currentUser.requireUsername(authorization);
        requireCanEditSenses(review, authorization);
        return review;
    }

    private boolean canChangeStatus(Review review, ReviewStatus nextStatus, String username) {
        return review.getStatus() != ReviewStatus.IN_PROGRESS
                || isAssignee(review, username)
                || (nextStatus == ReviewStatus.IN_PROGRESS && review.getAssignee() == null);
    }

    private boolean isAssignee(Review review, String username) {
        return username != null && username.equals(review.getAssignee());
    }

    private String requireCanEditExamplesAndSenses(Review review, String authorization) {
        String username = requireEditLockAllowsChanges(review, authorization);
        requireInProgress(review);
        requireKnownType(review);
        return username;
    }

    private void requireKnownType(Review review) {
        if (review.getType() == ReviewType.UNKNOWN) {
            throw new ConflictException("Vispirms veiciet pārbaudi Tēzaurā.");
        }
    }

    private boolean isInProgressAndDrafting(Review review) {
        return review.getStatus() == ReviewStatus.IN_PROGRESS && review.getStage() == ReviewStage.DRAFTING;
    }

    private NotFoundException reviewNotFound(UUID reviewId) {
        return new NotFoundException("Perēklis “" + reviewId + "” netika atrasts.");
    }
}
