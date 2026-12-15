package lv.tezaurs.tip.review.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import lv.tezaurs.tip.review.entity.Review;
import lv.tezaurs.tip.review.entity.ReviewHistory;
import lv.tezaurs.tip.review.entity.ReviewStatus;
import lv.tezaurs.tip.review.entity.ReviewSuggestionAction;
import lv.tezaurs.tip.review.entity.ReviewWorkflowState;
import lv.tezaurs.tip.review.repository.ReviewHistoryRepository;
import lv.tezaurs.tip.suggestion.entity.IncubatorSuggestion;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.SliceImpl;

class ReviewHistoryServiceTest {
    private final ReviewHistoryRepository repository = mock(ReviewHistoryRepository.class);
    private final ReviewAccessService reviewAccessService = mock(ReviewAccessService.class);
    private final ReviewHistoryService service = new ReviewHistoryService(repository, reviewAccessService);
    private final Review review = new Review("term", ReviewStatus.NEW, "review01");
    private final IncubatorSuggestion suggestion = new IncubatorSuggestion(42, "term", "definition");

    @Test
    void recordsWorkflowChangeOnlyWhenStateChanged() {
        ReviewWorkflowState unchanged = ReviewWorkflowState.from(review);
        service.recordWorkflowChange(review, unchanged, "editor");
        verify(repository, never()).save(any());

        review.setStatus(ReviewStatus.READY_FOR_REVIEW);
        service.recordWorkflowChange(review, unchanged, "editor");

        ArgumentCaptor<ReviewHistory> saved = ArgumentCaptor.forClass(ReviewHistory.class);
        verify(repository).save(saved.capture());
        assertThat(saved.getValue())
                .extracting(ReviewHistory::getChangedBy, event -> event.getChanges().current().status())
                .containsExactly("editor", ReviewStatus.READY_FOR_REVIEW);
    }

    @Test
    void recordsTitleChangeOnlyWhenTheTitleChanged() {
        service.recordTitleChange(review, "term", "editor");
        verify(repository, never()).save(any());

        review.setReviewedTerm("corrected");
        service.recordTitleChange(review, "term", "editor");

        ArgumentCaptor<ReviewHistory> saved = ArgumentCaptor.forClass(ReviewHistory.class);
        verify(repository).save(saved.capture());
        assertThat(saved.getValue())
                .extracting(event -> event.getChanges().title().previous(), event -> event.getChanges().title().current())
                .containsExactly("term", "corrected");
    }

    @Test
    void recordsMergeOnTargetReview() {
        service.recordMerge(review, suggestion, "editor");

        ArgumentCaptor<ReviewHistory> saved = ArgumentCaptor.forClass(ReviewHistory.class);
        verify(repository).save(saved.capture());
        assertThat(saved.getValue())
                .extracting(ReviewHistory::getReviewId, event -> event.getChanges().suggestion().action(), event -> event.getChanges().suggestion().suggestionId())
                .containsExactly(review.getId(), ReviewSuggestionAction.MERGED, 42);
    }

    @Test
    void recordsDetachOnBothReviews() {
        Review created = new Review("term", ReviewStatus.NEW, "review02");

        service.recordDetach(review, created, suggestion, "editor");

        ArgumentCaptor<ReviewHistory> saved = ArgumentCaptor.forClass(ReviewHistory.class);
        verify(repository, times(2)).save(saved.capture());
        assertThat(saved.getAllValues())
                .extracting(ReviewHistory::getReviewId, event -> event.getChanges().suggestion().action(),
                        event -> event.getChanges().suggestion().relatedReviewPublicId())
                .containsExactly(
                        tuple(review.getId(), ReviewSuggestionAction.DETACHED, "review02"),
                        tuple(created.getId(), ReviewSuggestionAction.CREATED_FROM_DETACH, "review01"));
    }

    @Test
    void recordsSenseDetachOnBothReviews() {
        Review created = new Review("term", ReviewStatus.NEW, "review02");

        service.recordSenseDetach(review, created, "Meaning", "editor");

        ArgumentCaptor<ReviewHistory> saved = ArgumentCaptor.forClass(ReviewHistory.class);
        verify(repository, times(2)).save(saved.capture());
        assertThat(saved.getAllValues())
                .extracting(ReviewHistory::getReviewId, event -> event.getChanges().suggestion().action(), event -> event.getChanges().suggestion().senseGloss())
                .containsExactly(
                        tuple(review.getId(), ReviewSuggestionAction.SENSE_DETACHED, "Meaning"),
                        tuple(created.getId(), ReviewSuggestionAction.CREATED_FROM_SENSE, "Meaning"));
    }

    @Test
    void readsFirstPageOrPageBeforeGivenId() {
        when(repository.findByReviewIdOrderByIdDesc(eq(review.getId()), any()))
                .thenReturn(new SliceImpl<>(List.of()));
        when(repository.findByReviewIdAndIdLessThanOrderByIdDesc(eq(review.getId()), anyLong(), any()))
                .thenReturn(new SliceImpl<>(List.of()));

        service.getHistory(review.getId(), null);
        service.getHistory(review.getId(), 10L);

        verify(repository).findByReviewIdOrderByIdDesc(eq(review.getId()), any());
        verify(repository).findByReviewIdAndIdLessThanOrderByIdDesc(eq(review.getId()), eq(10L), any());
    }
}
