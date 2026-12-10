package lv.tezaurs.tip.review.service;

import java.util.Arrays;
import java.util.List;
import java.util.Set;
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

    public Review getRequiredReview(UUID reviewId) {
        return reviews.findById(reviewId).orElseThrow(() -> reviewNotFound(reviewId));
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public Review lockRequiredReview(UUID reviewId) {
        return reviews.findLockedById(reviewId).orElseThrow(() -> reviewNotFound(reviewId));
    }

    public boolean canBeMergeSource(ReviewStatus status) {
        return status == ReviewStatus.NEW || status == ReviewStatus.READY_FOR_REVIEW || status == ReviewStatus.GARBAGE;
    }

    public boolean canDetachSuggestion(Review review, String username) {
        return username != null && (canBeMergeSource(review.getStatus())
                || (review.getStatus() == ReviewStatus.IN_PROGRESS && isAssignee(review, username)));
    }

    public void requireCanDetachSuggestion(Review review, String username) {
        if (!canDetachSuggestion(review, username)) {
            throw new ConflictException("Jums nav tiesību atdalīt ieteikumu no šī perēkļa.");
        }
    }

    public void requireCanMergeIntoReview(Review review, String username) {
        requireEditLockAllowsChanges(review, username);
        if (review.getStatus() == ReviewStatus.COMPLETED) {
            throw new ConflictException("Gatavam perēklim nevar pievienot citus perēkļus.");
        }
    }

    public void requireInProgress(Review review) {
        if (review.getStatus() != ReviewStatus.IN_PROGRESS) {
            throw new ConflictException("Izmaiņas iespējamas tikai stāvoklī “Apstrādē”.");
        }
    }

    public void requireReviewWithKnownType(UUID reviewId) {
        requireKnownType(getRequiredReview(reviewId));
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void lockReviewForExampleEdit(UUID reviewId, String authorization) {
        requireCanEditExamples(lockRequiredReview(reviewId), authorization);
    }

    public void requireCanEditExamples(Review review, String authorization) {
        requireCanEditExamplesAs(review, currentUser.usernameFrom(authorization).orElse(null));
    }

    public void requireCanEditExamplesAs(Review review, String username) {
        requireCanEditExamplesAndSenses(review, username);
    }

    public void requireCanEditSenses(Review review, String authorization) {
        requireCanEditExamplesAndSenses(review, currentUser.usernameFrom(authorization).orElse(null));
    }

    public void requireCanEditEntry(Review review, String authorization) {
        requireEditLockAllowsChanges(review, currentUser.usernameFrom(authorization).orElse(null));
        if (!isInProgressAndDrafting(review) || review.getType() != ReviewType.ENTRY) {
            throw new ConflictException(
                    "Jauna šķirkļa melnrakstu var labot tikai stāvoklī “Apstrādē”, kad vārda lietojums ir apstiprināts.");
        }
    }

    public void requireCanApproveSense(Review review, String authorization) {
        requireCanEditSenseDraft(review, authorization, "Pirms nozīmes apstiprināšanas apstipriniet vārda lietojumu.");
    }

    public void requireCanDetachSense(Review review, String authorization) {
        requireCanEditSenseDraft(review, authorization, "Pirms nozīmes atdalīšanas apstipriniet vārda lietojumu.");
    }

    public void requireCanReorderSenses(Review review, String authorization) {
        requireCanEditSenseDraft(review, authorization, "Pirms nozīmju kārtošanas apstipriniet vārda lietojumu.");
    }

    public List<ReviewStatus> availableStatusActions(Review review, String username) {
        if (username == null) {
            return List.of();
        }

        ReviewStatus status = review.getStatus();
        if (status == ReviewStatus.IN_PROGRESS && review.getAssignee() == null) {
            return List.of(ReviewStatus.IN_PROGRESS);
        }

        return Arrays.stream(ReviewStatus.values())
                .filter(nextStatus -> canTransitionStatus(status, nextStatus) && canChangeStatus(review, nextStatus, username))
                .toList();
    }

    public void requireCanEditStatus(Review review, ReviewStatus nextStatus, String username) {
        if (!canChangeStatus(review, nextStatus, username)) {
            throw new ConflictException(nextStatus == ReviewStatus.IN_PROGRESS
                    ? "Perēklis jau ir paņemts apstrādē."
                    : "Šo darbību var veikt tikai atbildīgais redaktors.");
        }
    }

    public void requireActiveAssignee(Review review, String username) {
        requireInProgress(review);
        if (!isAssignee(review, username)) {
            throw new ConflictException("Šo darbību var veikt tikai atbildīgais redaktors.");
        }
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public Review lockReviewForSenseModel(UUID reviewId, String authorization) {
        Review review = lockRequiredReview(reviewId);
        String username = currentUser.requireUsername(authorization);
        requireCanEditExamplesAndSenses(review, username);
        return review;
    }

    boolean canTransitionStatus(ReviewStatus current, ReviewStatus target) {
        return transitions(current).contains(target);
    }

    private Set<ReviewStatus> transitions(ReviewStatus current) {
        return switch (current) {
            case NEW -> Set.of(ReviewStatus.READY_FOR_REVIEW, ReviewStatus.IN_PROGRESS, ReviewStatus.GARBAGE);
            case READY_FOR_REVIEW -> Set.of(ReviewStatus.IN_PROGRESS, ReviewStatus.GARBAGE);
            case IN_PROGRESS -> Set.of(ReviewStatus.INVENTED, ReviewStatus.ALREADY_EXISTS, ReviewStatus.INSUFFICIENT_DATA,
                    ReviewStatus.NEEDS_EXPERT, ReviewStatus.COMPLETED, ReviewStatus.READY_FOR_REVIEW, ReviewStatus.GARBAGE);
            case INVENTED, INSUFFICIENT_DATA, NEEDS_EXPERT, ALREADY_EXISTS -> Set.of(ReviewStatus.IN_PROGRESS);
            case GARBAGE -> Set.of(ReviewStatus.READY_FOR_REVIEW);
            case COMPLETED -> Set.of();
        };
    }

    private boolean canChangeStatus(Review review, ReviewStatus nextStatus, String username) {
        return review.getStatus() != ReviewStatus.IN_PROGRESS
                || isAssignee(review, username)
                || (nextStatus == ReviewStatus.IN_PROGRESS && review.getAssignee() == null);
    }

    public void requireEditLockAllowsChanges(Review review, String username) {
        if (review.isEditingLocked() && !isAssignee(review, username)) {
            throw new ConflictException("Perēkli var labot tikai redaktors, kurš to slēdzis.");
        }
    }

    private boolean isAssignee(Review review, String username) {
        return username != null && username.equals(review.getAssignee());
    }

    private void requireCanEditExamplesAndSenses(Review review, String username) {
        requireEditLockAllowsChanges(review, username);
        requireInProgress(review);
        requireKnownType(review);
    }

    private void requireKnownType(Review review) {
        if (review.getType() == ReviewType.UNKNOWN) {
            throw new ConflictException("Vispirms veiciet pārbaudi Tēzaurā.");
        }
    }

    private void requireCanEditSenseDraft(Review review, String authorization, String notDraftingMessage) {
        requireCanEditSenses(review, authorization);
        if (!isInProgressAndDrafting(review)) {
            throw new ConflictException(notDraftingMessage);
        }
    }

    private boolean isInProgressAndDrafting(Review review) {
        return review.getStatus() == ReviewStatus.IN_PROGRESS && review.getStage() == ReviewStage.DRAFTING;
    }

    private NotFoundException reviewNotFound(UUID reviewId) {
        return new NotFoundException("Perēklis “" + reviewId + "” netika atrasts.");
    }
}
