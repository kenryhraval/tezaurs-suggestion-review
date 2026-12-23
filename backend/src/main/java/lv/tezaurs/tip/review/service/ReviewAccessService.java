package lv.tezaurs.tip.review.service;

import java.util.UUID;
import lombok.RequiredArgsConstructor;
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
public class ReviewAccessService {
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

    // Permission guards. The caller supplies the review it has already loaded.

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

    public void requireCanEditEntry(Review review, String username) {
        requireEditLockAllowsChanges(review, username);
        if (!isInProgressAndDrafting(review) || review.getType() != ReviewType.ENTRY) {
            throw new ConflictException(
                    "Jauna šķirkļa melnrakstu var labot tikai stāvoklī “Apstrādē”, kad vārda lietojums ir apstiprināts.");
        }
    }

    public void requireCanEditDraft(Review review, String username) {
        requireEditableReview(review, username);
        if (review.getStage() != ReviewStage.DRAFTING) {
            throw new ConflictException("Šo darbību var veikt tikai melnraksta sagatavošanas posmā.");
        }
    }

    public void requireCanEditStatus(Review review, ReviewStatus nextStatus, String username) {
        if (!canChangeStatus(review, username)) {
            throw new ConflictException(nextStatus == ReviewStatus.IN_PROGRESS
                    ? "Perēklis jau ir paņemts apstrādē."
                    : "Šo darbību var veikt tikai atbildīgais valodnieks.");
        }
    }

    public void requireActiveAssignee(Review review, String username) {
        requireInProgress(review);
        if (!isAssignee(review, username)) {
            throw new ConflictException("Šo darbību var veikt tikai atbildīgais valodnieks.");
        }
    }

    public void requireEditLockAllowsChanges(Review review, String username) {
        if (!editLockAllowsChanges(review, username)) {
            throw new ConflictException("Perēkli var labot tikai valodnieks, kurš to slēdzis.");
        }
    }

    public void requireCanCollectExamples(Review review, String username) {
        requireEditableReview(review, username);
        if (review.getStage() != ReviewStage.CHECKING_USAGE && review.getStage() != ReviewStage.DRAFTING) {
            throw new ConflictException("Vispirms pabeidziet pārbaudi vārdnīcā.");
        }
    }

    // Predicates for workflow decisions and available actions in API responses.

    public boolean canBeMergeSource(ReviewStatus status) {
        return status == ReviewStatus.NEW || status == ReviewStatus.READY_FOR_REVIEW || status == ReviewStatus.GARBAGE;
    }

    public boolean canEdit(Review review, String username) {
        return username != null && review.getStatus() == ReviewStatus.IN_PROGRESS
                && editLockAllowsChanges(review, username);
    }

    public boolean canDecide(Review review, String username) {
        return review.getStatus() == ReviewStatus.IN_PROGRESS && isAssignee(review, username);
    }

    public boolean canMergeIntoReview(Review review, String username) {
        return username != null && review.getStatus() != ReviewStatus.COMPLETED
                && editLockAllowsChanges(review, username);
    }

    public boolean canDetachSuggestion(Review review, String username) {
        return canDecide(review, username) || (username != null && canBeMergeSource(review.getStatus()));
    }

    public boolean canChangeStatus(Review review, String username) {
        return review.getStatus() != ReviewStatus.IN_PROGRESS || isAssignee(review, username);
    }

    // Private helpers.

    private boolean editLockAllowsChanges(Review review, String username) {
        return !review.isEditingLocked() || isAssignee(review, username);
    }

    private boolean isAssignee(Review review, String username) {
        return username != null && username.equals(review.getAssignee());
    }

    private void requireEditableReview(Review review, String username) {
        requireEditLockAllowsChanges(review, username);
        requireInProgress(review);
        if (review.getType() == ReviewType.UNKNOWN) {
            throw new ConflictException("Vispirms veiciet pārbaudi vārdnīcā.");
        }
    }

    private boolean isInProgressAndDrafting(Review review) {
        return review.getStatus() == ReviewStatus.IN_PROGRESS && review.getStage() == ReviewStage.DRAFTING;
    }

    private NotFoundException reviewNotFound(UUID reviewId) {
        return new NotFoundException("Perēklis “" + reviewId + "” netika atrasts.");
    }
}
