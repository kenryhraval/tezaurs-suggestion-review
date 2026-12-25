package lv.tezaurs.tip.review.service;

import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lv.tezaurs.tip.common.web.SliceResponse;
import lv.tezaurs.tip.review.dto.ReviewHistoryItemResponse;
import lv.tezaurs.tip.review.entity.Review;
import lv.tezaurs.tip.review.entity.ReviewHistory;
import lv.tezaurs.tip.review.entity.ReviewHistoryChanges;
import lv.tezaurs.tip.review.entity.ReviewHistoryChanges.SuggestionChange;
import lv.tezaurs.tip.review.entity.ReviewHistoryChanges.TitleChange;
import lv.tezaurs.tip.review.entity.ReviewSuggestionAction;
import lv.tezaurs.tip.review.entity.ReviewWorkflowState;
import lv.tezaurs.tip.review.repository.ReviewHistoryRepository;
import lv.tezaurs.tip.suggestion.entity.IncubatorSuggestion;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class ReviewHistoryService {
    private static final int HISTORY_PAGE_SIZE = 5;

    private final ReviewHistoryRepository reviewHistoryRepository;
    private final ReviewAccessService reviewAccessService;

    @Transactional(readOnly = true)
    public SliceResponse<ReviewHistoryItemResponse> getHistory(UUID reviewId, int page) {
        reviewAccessService.getReview(reviewId);
        return SliceResponse.from(reviewHistoryRepository
                .findByReviewIdOrderByIdDesc(reviewId, PageRequest.of(page, HISTORY_PAGE_SIZE))
                .map(ReviewHistoryItemResponse::from));
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void recordWorkflowChange(Review review, ReviewWorkflowState previous, String username) {
        ReviewWorkflowState current = ReviewWorkflowState.from(review);
        if (!previous.equals(current)) {
            reviewHistoryRepository.save(new ReviewHistory(review.getId(), username,
                    new ReviewHistoryChanges(previous, current, null, null)));
        }
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void recordTitleChange(Review review, String previousTitle, String username) {
        if (previousTitle.equals(review.getReviewedTerm())) return;

        ReviewWorkflowState state = ReviewWorkflowState.from(review);
        TitleChange title = new TitleChange(previousTitle, review.getReviewedTerm());
        reviewHistoryRepository.save(new ReviewHistory(review.getId(), username,
                new ReviewHistoryChanges(state, state, title, null)));
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void recordMerge(Review target, IncubatorSuggestion suggestion, String username) {
        recordSuggestionChange(target, suggestion, username, ReviewSuggestionAction.MERGED, null);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void recordDetach(Review source, Review target, IncubatorSuggestion suggestion, String username) {
        Objects.requireNonNull(source, "source review");
        Objects.requireNonNull(target, "target review");

        recordSuggestionChange(source, suggestion, username, ReviewSuggestionAction.DETACHED, target);
        recordSuggestionChange(target, suggestion, username, ReviewSuggestionAction.CREATED_FROM_DETACH, source);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void recordSenseDetach(Review source, Review target, String senseGloss, String username) {
        Objects.requireNonNull(source, "source review");
        Objects.requireNonNull(target, "target review");

        recordSenseChange(source, target, senseGloss, username, ReviewSuggestionAction.SENSE_DETACHED);
        recordSenseChange(target, source, senseGloss, username, ReviewSuggestionAction.CREATED_FROM_SENSE);
    }

    private void recordSuggestionChange(Review review, IncubatorSuggestion suggestion, String username,
            ReviewSuggestionAction action, Review relatedReview) {
        SuggestionChange change = new SuggestionChange(action, suggestion.getId(), suggestion.getLemma(),
                suggestion.getCreatedAt(), relatedReview == null ? null : relatedReview.getPublicId(),
                relatedReview == null ? null : relatedReview.getReviewedTerm(), null);
        saveSuggestionChange(review, username, change);
    }

    private void recordSenseChange(Review review, Review relatedReview, String gloss, String username,
            ReviewSuggestionAction action) {
        SuggestionChange change = new SuggestionChange(action, null, null, null,
                relatedReview.getPublicId(), relatedReview.getReviewedTerm(), gloss);
        saveSuggestionChange(review, username, change);
    }

    private void saveSuggestionChange(Review review, String username, SuggestionChange change) {
        ReviewWorkflowState state = ReviewWorkflowState.from(review);
        reviewHistoryRepository.save(new ReviewHistory(review.getId(), username,
                new ReviewHistoryChanges(state, state, null, change)));
    }
}
