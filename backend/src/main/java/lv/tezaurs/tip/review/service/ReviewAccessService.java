package lv.tezaurs.tip.review.service;

import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lv.tezaurs.tip.common.error.ConflictException;
import lv.tezaurs.tip.common.error.NotFoundException;
import lv.tezaurs.tip.common.web.ProxyUsernameResolver;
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
    private final ProxyUsernameResolver proxyUsernameResolver;

    public Review getRequiredReview(UUID reviewId) {
        return reviewRepository.findById(reviewId).orElseThrow(() -> reviewNotFound(reviewId));
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public Review lockRequiredReview(UUID reviewId) {
        return reviewRepository.findLockedById(reviewId).orElseThrow(() -> reviewNotFound(reviewId));
    }

    public boolean canBeMergeSource(ReviewStatus status) {
        return status == ReviewStatus.NEW || status == ReviewStatus.READY_FOR_REVIEW || status == ReviewStatus.GARBAGE;
    }

    boolean canEdit(Review review, String username) {
        return username != null && review.getStatus() == ReviewStatus.IN_PROGRESS
                && editLockAllowsChanges(review, username);
    }

    boolean canDecide(Review review, String username) {
        return review.getStatus() == ReviewStatus.IN_PROGRESS && isAssignee(review, username);
    }

    boolean canMergeIntoReview(Review review, String username) {
        return username != null && review.getStatus() != ReviewStatus.COMPLETED
                && editLockAllowsChanges(review, username);
    }

    public boolean canDetachSuggestion(Review review, String username) {
        return canDecide(review, username) || (username != null && canBeMergeSource(review.getStatus()));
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

    @Transactional(propagation = Propagation.MANDATORY)
    public void lockReviewForExampleEdit(UUID reviewId, String authorization) {
        requireCanEditExamples(lockRequiredReview(reviewId), authorization);
    }

    public void requireCanEditExamples(Review review, String authorization) {
        requireCanEditExamplesAndSenses(review, proxyUsernameResolver.requireUsername(authorization));
    }

    public void requireCanEditSenses(Review review, String authorization) {
        requireCanEditExamplesAndSenses(review, proxyUsernameResolver.requireUsername(authorization));
    }

    public void requireCanEditEntry(Review review, String authorization) {
        requireEditLockAllowsChanges(review, proxyUsernameResolver.requireUsername(authorization));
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

    public void requireCanEditStatus(Review review, ReviewStatus nextStatus, String username) {
        if (!canChangeStatus(review, username)) {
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

    public Review getReviewForSenseModel(UUID reviewId, String authorization) {
        Review review = getRequiredReview(reviewId);
        requireCanEditSenses(review, authorization);
        return review;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void lockReviewForSenseModel(UUID reviewId, String authorization) {
        requireCanEditSenses(lockRequiredReview(reviewId), authorization);
    }

    boolean canChangeStatus(Review review, String username) {
        return review.getStatus() != ReviewStatus.IN_PROGRESS || isAssignee(review, username);
    }

    public void requireEditLockAllowsChanges(Review review, String username) {
        if (!editLockAllowsChanges(review, username)) {
            throw new ConflictException("Perēkli var labot tikai redaktors, kurš to slēdzis.");
        }
    }

    private boolean editLockAllowsChanges(Review review, String username) {
        return !review.isEditingLocked() || isAssignee(review, username);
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
        if (review.getStage() != ReviewStage.DRAFTING) {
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
