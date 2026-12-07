package lv.tezaurs.tip.review.service;

import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lv.tezaurs.tip.review.dto.ReviewHistoryPageResponse;
import lv.tezaurs.tip.review.entity.Review;
import lv.tezaurs.tip.review.entity.ReviewHistory;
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
    private static final PageRequest FIRST_HISTORY_PAGE = PageRequest.ofSize(1);
    private static final PageRequest HISTORY_PAGE = PageRequest.ofSize(5);

    private final ReviewHistoryRepository reviewHistoryRepository;
    private final ReviewEditService reviewEdits;

    @Transactional(readOnly = true)
    public ReviewHistoryPageResponse getHistory(UUID reviewId, Long before) {
        reviewEdits.getRequiredReview(reviewId);
        return ReviewHistoryPageResponse.from(before == null
                ? reviewHistoryRepository.findByReviewIdOrderByIdDesc(reviewId, FIRST_HISTORY_PAGE)
                : reviewHistoryRepository.findByReviewIdAndIdLessThanOrderByIdDesc(reviewId, before, HISTORY_PAGE));
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void recordWorkflowChange(Review review, ReviewWorkflowState previous, String username) {
        ReviewWorkflowState current = ReviewWorkflowState.from(review);
        if (!previous.equals(current)) {
            reviewHistoryRepository.save(new ReviewHistory(review.getId(), username, previous, current));
        }
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void recordMerge(Review target, IncubatorSuggestion suggestion, String username) {
        recordSuggestionChange(target, suggestion, username, ReviewSuggestionAction.MERGED, null);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void recordDetach(Review source, Review target, IncubatorSuggestion suggestion, String username) {
        recordSuggestionChange(source, suggestion, username, ReviewSuggestionAction.DETACHED, target);
        recordSuggestionChange(target, suggestion, username, ReviewSuggestionAction.CREATED_FROM_DETACH, source);
    }

    private void recordSuggestionChange(Review review, IncubatorSuggestion suggestion, String username,
            ReviewSuggestionAction action, Review relatedReview) {
        ReviewWorkflowState state = ReviewWorkflowState.from(review);
        ReviewHistory history = new ReviewHistory(review.getId(), username, state, state);
        history.setSuggestionAction(action);
        history.setSuggestionId(suggestion.getId());
        history.setSuggestionTerm(suggestion.getLemma());
        history.setSuggestionSubmittedAt(suggestion.getCreatedAt());
        if (relatedReview != null) {
            history.setRelatedReviewPublicId(relatedReview.getPublicId());
            history.setRelatedReviewTerm(relatedReview.getReviewedTerm());
        }
        reviewHistoryRepository.save(history);
    }
}
