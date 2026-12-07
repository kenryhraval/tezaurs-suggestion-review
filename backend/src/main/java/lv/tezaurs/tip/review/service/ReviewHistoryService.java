package lv.tezaurs.tip.review.service;

import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lv.tezaurs.tip.review.dto.ReviewHistoryPageResponse;
import lv.tezaurs.tip.review.entity.Review;
import lv.tezaurs.tip.review.entity.ReviewHistory;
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
        reviewHistoryRepository.save(ReviewHistory.fromMerge(target, suggestion, username));
    }
}
