package lv.tezaurs.tip.review.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lv.tezaurs.tip.auth.service.CurrentUserService;
import lv.tezaurs.tip.common.error.ConflictException;
import lv.tezaurs.tip.common.error.NotFoundException;
import lv.tezaurs.tip.entry.repository.EntryRepository;
import lv.tezaurs.tip.entry.service.EntryService;
import lv.tezaurs.tip.example.repository.ExampleRepository;
import lv.tezaurs.tip.review.dto.ReviewResponse;
import lv.tezaurs.tip.review.dto.ReviewSort;
import lv.tezaurs.tip.review.dto.ReviewSuggestionResponse;
import lv.tezaurs.tip.review.dto.UpdateReviewTitleRequest;
import lv.tezaurs.tip.review.dto.UpdateReviewTypeRequest;
import lv.tezaurs.tip.review.dto.UpdateStatusRequest;
import lv.tezaurs.tip.review.dto.UsageDecisionRequest;
import lv.tezaurs.tip.review.entity.Review;
import lv.tezaurs.tip.review.entity.ReviewStage;
import lv.tezaurs.tip.review.entity.ReviewStatus;
import lv.tezaurs.tip.review.entity.ReviewSuggestion;
import lv.tezaurs.tip.review.entity.ReviewType;
import lv.tezaurs.tip.review.entity.UsageDecision;
import lv.tezaurs.tip.review.repository.ReviewRepository;
import lv.tezaurs.tip.review.repository.ReviewSuggestionRepository;
import lv.tezaurs.tip.sense.entity.Sense;
import lv.tezaurs.tip.sense.repository.SenseRepository;
import lv.tezaurs.tip.sense.service.SenseService;
import lv.tezaurs.tip.suggestion.entity.IncubatorSuggestion;
import lv.tezaurs.tip.tezaurs.repository.TezaursEntryRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;

class ReviewServiceTest {
    private final ReviewRepository reviews = mock(ReviewRepository.class);
    private final ReviewSuggestionRepository reviewSuggestions = mock(ReviewSuggestionRepository.class);
    private final TezaursEntryRepository tezaursEntries = mock(TezaursEntryRepository.class);
    private final EntryService entries = mock(EntryService.class);
    private final EntryRepository draftEntries = mock(EntryRepository.class);
    private final ExampleRepository reviewExamples = mock(ExampleRepository.class);
    private final SenseRepository senses = mock(SenseRepository.class);
    private final CurrentUserService currentUserService = spy(new CurrentUserService());
    private final ReviewService service = new ReviewService(reviews, reviewSuggestions, tezaursEntries,
            entries, senses, mock(SenseService.class), draftEntries, reviewExamples,
            new ReviewEditService(reviews, currentUserService));

    @BeforeEach
    void setUp() {
        when(currentUserService.usernameFrom(org.mockito.ArgumentMatchers.anyString()))
                .thenAnswer(call -> Optional.of(call.getArgument(0, String.class)));
        when(reviews.save(any(Review.class))).thenAnswer(call -> call.getArgument(0));
    }

    @Nested
    class DuplicatesAndQueue {
        @ParameterizedTest
        @ValueSource(booleans = {false, true})
        void rejectsMergingWhenEitherReviewIsCompleted(boolean sourceReviewIsCompleted) {
            Review sourceReview = createInProgressReview();
            Review target = createInProgressReview();
            (sourceReviewIsCompleted ? sourceReview : target).setStatus(ReviewStatus.COMPLETED);
            ReviewSuggestion link = new ReviewSuggestion(createSuggestion(), sourceReview);
            when(reviews.findLockedById(sourceReview.getId())).thenReturn(Optional.of(sourceReview));
            when(reviews.findLockedById(target.getId())).thenReturn(Optional.of(target));

            assertThatThrownBy(() -> service.mergeIntoReview(target.getId(), List.of(sourceReview.getId()), "editor"))
                    .isInstanceOf(ConflictException.class);

            assertThat(link.getReview()).isSameAs(sourceReview);
            verify(reviewSuggestions, never()).flush();
            verify(reviews, never()).delete(any());
        }

        @Test
        void doesNotMoveSuggestionsIfTheOtherReviewIsMissingAfterWaitingForItsLock() {
            Review sourceReview = createInProgressReview();
            UUID missingTargetId = new UUID(0, 2);
            ReviewSuggestion link = new ReviewSuggestion(createSuggestion(), sourceReview);
            when(reviews.findLockedById(sourceReview.getId())).thenReturn(Optional.of(sourceReview));
            when(reviews.findLockedById(missingTargetId)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.mergeIntoReview(missingTargetId, List.of(sourceReview.getId()), "editor"))
                    .isInstanceOf(NotFoundException.class);

            assertThat(sourceReview.getSuggestions()).containsExactly(link);
            assertThat(link.getReview()).isSameAs(sourceReview);
            verify(reviewSuggestions, never()).flush();
            verify(reviews, never()).delete(any());
        }

        @Test
        void rejectsMergingAReviewIntoItself() {
            IncubatorSuggestion suggestion = createSuggestion();
            Review ongoing = createInProgressReview();
            ReviewSuggestion link = new ReviewSuggestion(suggestion, ongoing);
            when(reviews.findLockedById(link.getReview().getId())).thenReturn(Optional.of(link.getReview()));
            assertThatThrownBy(() -> service.mergeIntoReview(ongoing.getId(), List.of(ongoing.getId()), "editor"))
                    .isInstanceOf(ConflictException.class);
            verify(reviews, never()).delete(any());
            verify(reviewSuggestions, never()).save(any());
        }

        @ParameterizedTest
        @EnumSource(value = ReviewStatus.class, names = "COMPLETED", mode = EnumSource.Mode.EXCLUDE)
        void mergingPreservesTheDestinationStatus(ReviewStatus status) {
            IncubatorSuggestion suggestion = createSuggestion();
            Review sourceReview = createInProgressReview();
            ReviewSuggestion link = new ReviewSuggestion(suggestion, sourceReview);
            Review target = createInProgressReview();
            target.setType(ReviewType.SENSE);
            target.setMatchedEntryId(42);
            target.setStatus(status);
            when(reviews.findLockedById(link.getReview().getId())).thenReturn(Optional.of(link.getReview()));
            when(reviews.findLockedById(target.getId())).thenReturn(Optional.of(target));

            var result = service.mergeIntoReview(target.getId(), List.of(link.getReview().getId()), "editor");

            assertThat(result.status()).isEqualTo(status);
            assertThat(target.getMatchedEntryId()).isEqualTo(42);
            assertThat(target.getType()).isEqualTo(ReviewType.SENSE);
            verify(reviews).delete(sourceReview);
        }

        @Test
        void mergesAllSuggestionsOfAWorkedReviewAndKeepsTheDestinationData() {
            IncubatorSuggestion suggestion = createSuggestion();
            Review preliminary = createInProgressReview();
            ReviewSuggestion link = new ReviewSuggestion(suggestion, preliminary);
            ReviewSuggestion other = new ReviewSuggestion(new IncubatorSuggestion(43, "term", "definition"), preliminary);
            Review target = createInProgressReview();
            new ReviewSuggestion(new IncubatorSuggestion(44, "target", "definition"), target);
            preliminary.setType(ReviewType.ENTRY);
            preliminary.setUsageDecision(UsageDecision.USED);
            when(reviews.findLockedById(link.getReview().getId())).thenReturn(Optional.of(link.getReview()));
            when(reviews.findLockedById(target.getId())).thenReturn(Optional.of(target));

            var result = service.mergeIntoReview(target.getId(), List.of(link.getReview().getId()), "editor");

            assertThat(result.sources()).extracting(ReviewSuggestionResponse::id).containsExactly(42, 43, 44);
            assertThat(link.getReview()).isSameAs(target);
            assertThat(other.getReview()).isSameAs(target);
            assertThat(preliminary.getSuggestions()).isEmpty();
            assertThat(target.getStatus()).isEqualTo(ReviewStatus.IN_PROGRESS);
            assertThat(target.getType()).isEqualTo(ReviewType.UNKNOWN);
            var order = org.mockito.Mockito.inOrder(reviewSuggestions, reviews);
            order.verify(reviewSuggestions).flush();
            order.verify(reviews).delete(preliminary);
        }

        @Test
        void listsReviewsWithTheirSuggestionCounts() {
            Review review = new Review("term", ReviewStatus.READY_FOR_REVIEW, "review01");
            review.setLastStatusChangedBy("reviewer");
            new ReviewSuggestion(new IncubatorSuggestion(1, "term", "one meaning"), review);
            new ReviewSuggestion(new IncubatorSuggestion(2, "term", "another meaning"), review);
            when(reviews.findForReviewQueue(
                    org.mockito.ArgumentMatchers.eq(ReviewStatus.READY_FOR_REVIEW),
                    org.mockito.ArgumentMatchers.eq(List.of(ReviewType.values())),
                    org.mockito.ArgumentMatchers.isNull(),
                    org.mockito.ArgumentMatchers.eq("term"), any(Pageable.class)))
                    .thenReturn(new PageImpl<>(List.of(review)));
            var page = service.list(ReviewStatus.READY_FOR_REVIEW, null, null,
                    " term ", 0, 20, ReviewSort.MOST_SUGGESTIONS);

            assertThat(page.items()).singleElement()
                    .satisfies(result -> {
                        assertThat(result.id()).isEqualTo(review.getId());
                        assertThat(result.publicId()).isEqualTo("review01");
                        assertThat(result.sourceCount()).isEqualTo(2);
                    });
        }

        @Test
        void detachesOneSuggestionWithoutChangingTheReviewDecision() {
            Review review = createInProgressReview();
            ReviewSuggestion detached = new ReviewSuggestion(createSuggestion(), review);
            ReviewSuggestion retained = new ReviewSuggestion(new IncubatorSuggestion(43, "other", "definition"), review);
            review.setType(ReviewType.SENSE);
            review.setMatchedEntryId(42);
            when(reviews.findLockedById(review.getId())).thenReturn(Optional.of(review));

            var response = service.moveSuggestionToNewReview(review.getId(), 42, "editor");

            assertThat(response.sources()).extracting(ReviewSuggestionResponse::id).containsExactly(43);
            assertThat(review.getSuggestions()).containsExactly(retained);
            assertThat(review.getStatus()).isEqualTo(ReviewStatus.IN_PROGRESS);
            assertThat(review.getMatchedEntryId()).isEqualTo(42);
            Review newReview = detached.getReview();
            assertThat(newReview.getPublicId()).matches("[a-z0-9]{6}");
            assertThat(newReview).isNotSameAs(review);
            assertThat(newReview.getStatus()).isEqualTo(ReviewStatus.NEW);
            assertThat(newReview.getLastStatusChangedBy()).isNull();
            assertThat(newReview.getSuggestions()).containsExactly(detached);
            verify(reviews).save(newReview);
            verify(reviewSuggestions, never()).delete(any());
            verify(reviews, never()).delete(any());
        }

        @Test
        void rejectsDetachingTheLastSuggestionOrASuggestionFromAnotherReview() {
            Review review = createInProgressReview();
            new ReviewSuggestion(createSuggestion(), review);
            when(reviews.findLockedById(review.getId())).thenReturn(Optional.of(review));

            assertThatThrownBy(() -> service.moveSuggestionToNewReview(review.getId(), 42, "editor"))
                    .isInstanceOf(ConflictException.class);
            assertThatThrownBy(() -> service.moveSuggestionToNewReview(review.getId(), 99, "editor"))
                    .isInstanceOf(NotFoundException.class);
            assertThat(review.getSuggestions()).hasSize(1);
            verify(reviewSuggestions, never()).delete(any());
        }

        private static IncubatorSuggestion createSuggestion() {
            return new IncubatorSuggestion(42, "term", "definition");
        }

        private static Review createInProgressReview() {
            Review review = new Review("term", ReviewStatus.IN_PROGRESS, "review01");
            return review;
        }
    }

    @Nested
    class Workflow {
        private void stubReviewLookup(Review review) {
            when(reviews.findLockedById(review.getId())).thenReturn(Optional.of(review));
        }

        private void changeReviewStatus(Review review, ReviewStatus status, String username) {
            stubReviewLookup(review);
            service.changeStatus(review.getId(), new UpdateStatusRequest(status), username);
        }

        private void changeReviewType(Review review, ReviewType type, Integer entryId, boolean alreadyExists, String username) {
            stubReviewLookup(review);
            if (entryId != null) {
                when(tezaursEntries.existsById(entryId)).thenReturn(true);
            }
            service.changeType(review.getId(),
                    new UpdateReviewTypeRequest(type, entryId, alreadyExists, false), username);
        }

        private void saveUsageDecision(Review review, UsageDecision decision, String note, String username) {
            stubReviewLookup(review);
            service.recordUsageDecision(review.getId(),
                    new UsageDecisionRequest(decision, note), username);
        }

        private void updateReviewTitle(Review review, String title) {
            stubReviewLookup(review);
            service.updateTitle(review.getId(), new UpdateReviewTitleRequest(title), "editor");
        }

        @Test
        void importedInProgressReviewsCanBeClaimedWithoutReplacingAnExistingReviewer() {
            Review review = new Review("vārds", ReviewStatus.IN_PROGRESS, "review01");

            when(reviews.findById(review.getId())).thenReturn(Optional.of(review));
            assertThat(service.findById(review.getId(), "mikus").availableStatusActions())
                    .containsExactly(ReviewStatus.IN_PROGRESS);
            assertThat(service.findById(review.getId(), null).availableStatusActions()).isEmpty();

            stubReviewLookup(review);
            var claimed = service.changeStatus(review.getId(), new UpdateStatusRequest(ReviewStatus.IN_PROGRESS), "mikus");
            assertThat(claimed.availableStatusActions())
                    .containsExactlyInAnyOrder(ReviewStatus.READY_FOR_REVIEW, ReviewStatus.GARBAGE, ReviewStatus.COMPLETED,
                            ReviewStatus.INVENTED, ReviewStatus.ALREADY_EXISTS, ReviewStatus.INSUFFICIENT_DATA,
                            ReviewStatus.NEEDS_EXPERT);
            assertThat(service.findById(review.getId(), "laura").availableStatusActions()).isEmpty();

            assertThatThrownBy(() -> changeReviewStatus(review, ReviewStatus.IN_PROGRESS, "laura"))
                    .isInstanceOf(ConflictException.class);

            assertThat(review.getStatus()).isEqualTo(ReviewStatus.IN_PROGRESS);
            assertThat(review.getAssignee()).isEqualTo("mikus");
            assertThat(review.getLastStatusChangedBy()).isEqualTo("mikus");
        }

        @Test
        void recordsReviewData() {
            Review review = createInProgressReview();
            updateReviewTitle(review, "corrected");
            assertThat(review.getPublicId()).isEqualTo("review01");
            changeReviewType(review, ReviewType.SENSE, 42, false, "reviewer");

            assertThat(review.getReviewedTerm()).isEqualTo("corrected");
            assertThat(review.getType()).isEqualTo(ReviewType.SENSE);
        }

        @Test
        void closingASenseReviewAsAlreadyExistingKeepsItsTargetEntry() {
            Review review = createInProgressReview();
            changeReviewType(review, ReviewType.SENSE, 42, false, "reviewer");

            changeReviewStatus(review, ReviewStatus.ALREADY_EXISTS, "reviewer");

            assertThat(review.getStatus()).isEqualTo(ReviewStatus.ALREADY_EXISTS);
            assertThat(review.getType()).isEqualTo(ReviewType.SENSE);
            assertThat(review.getMatchedEntryId()).isEqualTo(42);
        }

        @Test
        void cannotCloseAsAlreadyExistingWhenTheSelectedEntryNoLongerExists() {
            Review review = createInProgressReview();
            changeReviewType(review, ReviewType.SENSE, 42, false, "reviewer");
            when(tezaursEntries.existsById(42)).thenReturn(false);

            assertThatThrownBy(() -> changeReviewStatus(review, ReviewStatus.ALREADY_EXISTS, "reviewer"))
                    .isInstanceOf(ConflictException.class)
                    .hasMessage("Izvēlētais Tēzaura šķirklis netika atrasts.");

            assertThat(review.getStatus()).isEqualTo(ReviewStatus.IN_PROGRESS);
            assertThat(review.getLastStatusChangedBy()).isEqualTo("reviewer");
            assertThat(review.getType()).isEqualTo(ReviewType.SENSE);
            assertThat(review.getMatchedEntryId()).isEqualTo(42);
        }

        @Test
        void closingAsAlreadyExistingStillRequiresAMatchingEntry() {
            Review review = createInProgressReview();
            changeReviewType(review, ReviewType.ENTRY, null, false, "reviewer");
            saveUsageDecision(review, lv.tezaurs.tip.review.entity.UsageDecision.USED, null, "reviewer");

            assertThatThrownBy(() -> changeReviewStatus(review, ReviewStatus.ALREADY_EXISTS, "reviewer"))
                    .isInstanceOf(ConflictException.class)
                    .hasMessage("Izvēlieties atbilstošo Tēzaura šķirkli.");
            assertThat(review.getStatus()).isEqualTo(ReviewStatus.IN_PROGRESS);
            assertThat(review.getType()).isEqualTo(ReviewType.ENTRY);
        }

        @Test
        void rejectsReviewDataThatDoesNotMatchTheTezaursCheck() {
            Review review = createInProgressReview();

            assertThatThrownBy(() -> changeReviewType(review, ReviewType.ENTRY, 42, false, "reviewer"))
                    .isInstanceOf(ConflictException.class);
            assertThatThrownBy(() -> changeReviewType(review, ReviewType.SENSE, null, false, "reviewer"))
                    .isInstanceOf(ConflictException.class);

        }

        @Test
        void rejectsContradictoryTypeChoicesWithoutChangingTheReview() {
            Review review = createInProgressReview();

            assertThatThrownBy(() -> changeReviewType(review, ReviewType.ENTRY, null, true, "reviewer"))
                    .isInstanceOf(ConflictException.class);
            assertThatThrownBy(() -> changeReviewType(review, ReviewType.UNKNOWN, 42, false, "reviewer"))
                    .isInstanceOf(ConflictException.class);
            assertThatThrownBy(() -> changeReviewType(review, null, null, false, "reviewer"))
                    .isInstanceOf(ConflictException.class);

            assertThat(review.getType()).isEqualTo(ReviewType.UNKNOWN);
            assertThat(review.getMatchedEntryId()).isNull();
            assertThat(review.getStatus()).isEqualTo(ReviewStatus.IN_PROGRESS);
        }

        @Test
        void selectingAnExistingMeaningClosesTheReviewAndFurtherEditsRequireResuming() {
            Review review = createInProgressReview();

            changeReviewType(review, ReviewType.SENSE, 42, true, "reviewer");
            assertThat(review.getAssignee()).isNull();

            assertThat(review.getType()).isEqualTo(ReviewType.SENSE);
            assertThat(review.getMatchedEntryId()).isEqualTo(42);
            assertThat(review.getStatus()).isEqualTo(ReviewStatus.ALREADY_EXISTS);
            assertThat(review.getLastStatusChangedBy()).isEqualTo("reviewer");

            assertThatThrownBy(() -> changeReviewType(review, ReviewType.SENSE, 99, false, "editor"))
                    .isInstanceOf(ConflictException.class);
            assertThat(review.getStatus()).isEqualTo(ReviewStatus.ALREADY_EXISTS);
            assertThat(review.getMatchedEntryId()).isEqualTo(42);
            assertThat(review.getLastStatusChangedBy()).isEqualTo("reviewer");

            changeReviewStatus(review, ReviewStatus.IN_PROGRESS, "editor");
            assertThatThrownBy(() -> changeReviewType(review, ReviewType.SENSE, 99, false, "editor"))
                    .isInstanceOf(ConflictException.class);
            verify(reviewExamples, never()).deleteForReview(review.getId());

            service.changeType(review.getId(), new UpdateReviewTypeRequest(ReviewType.SENSE, 99, false, true), "editor");

            verify(reviewExamples).deleteForReview(review.getId());
            verify(senses).deleteForReview(review.getId());
            verify(draftEntries).deleteForReview(review.getId());

            assertThat(review.getType()).isEqualTo(ReviewType.SENSE);
            assertThat(review.getMatchedEntryId()).isEqualTo(99);
            assertThat(review.getStatus()).isEqualTo(ReviewStatus.IN_PROGRESS);
            assertThat(review.getLastStatusChangedBy()).isEqualTo("editor");
        }

        @ParameterizedTest
        @EnumSource(value = ReviewStatus.class, names = "IN_PROGRESS", mode = EnumSource.Mode.EXCLUDE)
        void requiresResumingBeforeChangingTheTezaursCheck(ReviewStatus status) {
            Review review = createInProgressReview();
            review.setType(ReviewType.ENTRY);
            review.setStatus(status);
            Review paused = review;
            ReviewType previousCheck = paused.getType();

            assertThatThrownBy(() -> changeReviewType(paused, ReviewType.SENSE, 42, false, "reviewer"))
                    .isInstanceOf(ConflictException.class)
                    .hasMessageContaining("Apstrādē");
            assertThat(paused.getStatus()).isEqualTo(status);
            assertThat(paused.getType()).isEqualTo(previousCheck);
            assertThat(paused.getMatchedEntryId()).isNull();
        }

        @ParameterizedTest
        @EnumSource(value = ReviewStatus.class, names = "IN_PROGRESS", mode = EnumSource.Mode.EXCLUDE)
        void requiresResumingBeforeChangingTheTitle(ReviewStatus status) {
            Review review = createInProgressReview();
            review.setType(ReviewType.SENSE);
            review.setMatchedEntryId(42);
            review.setStatus(status);
            Review paused = review;

            assertThatThrownBy(() -> updateReviewTitle(paused, "changed"))
                    .isInstanceOf(ConflictException.class)
                    .hasMessageContaining("Apstrādē");
            assertThat(paused.getReviewedTerm()).isEqualTo("submitted");
        }

        private Review createInProgressReview() {
            Review review = new Review("submitted", ReviewStatus.IN_PROGRESS, "review01");
            review.setLastStatusChangedBy("reviewer");
            review.setAssignee("reviewer");
            stubReviewLookup(review);
            return review;
        }

        @ParameterizedTest
        @EnumSource(value = ReviewStatus.class, names = {
                "READY_FOR_REVIEW", "GARBAGE", "COMPLETED", "INVENTED",
                "ALREADY_EXISTS", "INSUFFICIENT_DATA", "NEEDS_EXPERT"})
        void recordsWhoActuallyChangedTheStatus(ReviewStatus nextStatus) {
            Review review = createInProgressReview();
            changeReviewType(review, ReviewType.SENSE, 42, false, "reviewer");
            saveUsageDecision(review, UsageDecision.USED, null, "reviewer");

            when(senses.findAllByReviewIdOrderByOrderNoAscIdAsc(review.getId()))
                    .thenReturn(List.of(createApprovedSense(review.getId())));
            review.setAssignee("editor");
            review.setEditingLocked(true);
            changeReviewStatus(review, nextStatus, "editor");

            assertThat(review.getStatus()).isEqualTo(nextStatus);
            assertThat(review.getLastStatusChangedBy()).isEqualTo("editor");
            assertThat(review.getAssignee()).isNull();
            assertThat(review.isEditingLocked()).isFalse();
        }

        @Test
        void recordsUsageStatusChangesButNotRepeatedDecisionsOrTitleEdits() {
            Review review = createInProgressReview();
            changeReviewType(review, ReviewType.ENTRY, null, false, "reviewer");
            saveUsageDecision(review, UsageDecision.USED, null, "reviewer");
            assertThat(review.getLastStatusChangedBy()).isEqualTo("reviewer");
            updateReviewTitle(review, "corrected");
            assertThat(review.getLastStatusChangedBy()).isEqualTo("reviewer");

            saveUsageDecision(review, UsageDecision.NOT_CONFIRMED, null, "reviewer");
            assertThat(review.getLastStatusChangedBy()).isEqualTo("reviewer");
            changeReviewStatus(review, ReviewStatus.IN_PROGRESS, "linguist");
            saveUsageDecision(review, UsageDecision.INVENTED, null, "linguist");
            assertThat(review.getLastStatusChangedBy()).isEqualTo("linguist");
            changeReviewStatus(review, ReviewStatus.IN_PROGRESS, "expert");
            saveUsageDecision(review, UsageDecision.USED, null, "expert");
            assertThat(review.getLastStatusChangedBy()).isEqualTo("expert");
        }

        @Test
        void recordsThePersonWhoReleasedTheReview() {
            Review review = new Review("submitted", ReviewStatus.NEW, "review01");
            changeReviewStatus(review, ReviewStatus.READY_FOR_REVIEW, "sorter");
            changeReviewStatus(review, ReviewStatus.IN_PROGRESS, "owner");
            assertThat(review.getLastStatusChangedBy()).isEqualTo("owner");

            changeReviewStatus(review, ReviewStatus.READY_FOR_REVIEW, "owner");

            assertThat(review.getLastStatusChangedBy()).isEqualTo("owner");

            assertThatThrownBy(() -> changeReviewStatus(review, ReviewStatus.NEW, "visitor"))
                    .isInstanceOf(ConflictException.class);
            assertThat(review.getLastStatusChangedBy()).isEqualTo("owner");
        }

        @Test
        void takingAnAlreadyActiveReviewKeepsTheUsageAnswer() {
            Review review = createInProgressReview();
            changeReviewType(review, ReviewType.ENTRY, null, false, "reviewer");
            saveUsageDecision(review, UsageDecision.USED, null, "reviewer");

            changeReviewStatus(review, ReviewStatus.IN_PROGRESS, "reviewer");
            changeReviewStatus(review, ReviewStatus.IN_PROGRESS, "reviewer");

            assertThat(review.getUsageDecision()).isEqualTo(UsageDecision.USED);
        }

        @ParameterizedTest
        @EnumSource(value = UsageDecision.class, names = {"NOT_CONFIRMED", "INVENTED"})
        void usageDecisionCanChangeOnlyAfterResumingAPausedReview(UsageDecision previousDecision) {
            Review review = createInProgressReview();
            changeReviewType(review, ReviewType.ENTRY, null, false, "reviewer");
            saveUsageDecision(review, previousDecision, null, "reviewer");

            assertThatThrownBy(() -> saveUsageDecision(review, UsageDecision.USED, null, "editor"))
                    .isInstanceOf(ConflictException.class);
            assertThat(review.getUsageDecision()).isEqualTo(previousDecision);
            changeReviewStatus(review, ReviewStatus.IN_PROGRESS, "editor");
            assertThat(review.getUsageDecision()).isEqualTo(previousDecision);
            saveUsageDecision(review, UsageDecision.USED, null, "editor");

            assertThat(review.getStatus()).isEqualTo(ReviewStatus.IN_PROGRESS);
            assertThat(review.getUsageDecision()).isEqualTo(UsageDecision.USED);
        }

        @Test
        void unlockedReviewAllowsTitleEditsButReservesDecisionsForTheAssignee() {
            Review review = createInProgressReview();
            changeReviewType(review, ReviewType.SENSE, 42, false, "reviewer");

            updateReviewTitle(review, "corrected");
            assertThat(review.getReviewedTerm()).isEqualTo("corrected");
            assertThatThrownBy(() -> changeReviewStatus(review, ReviewStatus.READY_FOR_REVIEW, "editor"))
                    .isInstanceOf(ConflictException.class);
            assertThatThrownBy(() -> changeReviewType(review, ReviewType.SENSE, 42, true, "editor"))
                    .isInstanceOf(ConflictException.class);
            assertThatThrownBy(() -> saveUsageDecision(review, UsageDecision.INVENTED, null, "editor"))
                    .isInstanceOf(ConflictException.class);
            assertThat(review.getStatus()).isEqualTo(ReviewStatus.IN_PROGRESS);
            assertThat(review.getAssignee()).isEqualTo("reviewer");
        }

        @Test
        void lockedReviewRejectsChangesFromAnyoneOtherThanTheAssignee() {
            Review review = createInProgressReview();
            review.setAssignee("editor");
            review.setEditingLocked(true);

            assertThatThrownBy(() -> changeReviewStatus(review, ReviewStatus.NEEDS_EXPERT, null))
                    .isInstanceOf(ConflictException.class);
            assertThatThrownBy(() -> changeReviewType(review, ReviewType.SENSE, 42, false, "other"))
                    .isInstanceOf(ConflictException.class);
            assertThatThrownBy(() -> saveUsageDecision(review, UsageDecision.USED, null, "other"))
                    .isInstanceOf(ConflictException.class);
            assertThat(review.getStatus()).isEqualTo(ReviewStatus.IN_PROGRESS);
        }

        @ParameterizedTest
        @CsvSource({
                "READY_FOR_REVIEW, USED", "NEEDS_EXPERT, USED", "ALREADY_EXISTS, USED",
                "INSUFFICIENT_DATA, NOT_CONFIRMED", "INVENTED, INVENTED"
        })
        void resumingPreservesTheUsageAssessment(ReviewStatus status, UsageDecision decision) {
            Review review = createInProgressReview();
            review.setType(ReviewType.ENTRY);
            review.setStage(ReviewStage.CHECKING_USAGE);
            saveUsageDecision(review, decision, "Saved assessment", "reviewer");
            review.setStatus(status);
            review.setAssignee(null);

            changeReviewStatus(review, ReviewStatus.IN_PROGRESS, "editor");

            assertThat(review.getUsageDecision()).isEqualTo(decision);
            assertThat(review.getUsageNote()).isEqualTo("Saved assessment");
            assertThat(review.getLastStatusChangedBy()).isEqualTo("editor");
        }

        private static Sense createApprovedSense(UUID reviewId) {
            Sense sense = new Sense(reviewId);
            sense.setApproved(true);
            return sense;
        }
    }

    @Nested
    class Completion {
        @BeforeEach
        void setUpUser() {
        }

        @Test
        void requiresDictionaryCheckBeforeCompletion() {
            Review review = stubReviewForCompletion(ReviewType.UNKNOWN, null);

            assertCompletionRejected(review, "Vispirms veiciet pārbaudi Tēzaurā.");
        }

        @Test
        void requiresConfirmedUsageForNewEntries() {
            Review review = stubReviewForCompletion(ReviewType.ENTRY, null);

            assertCompletionRejected(review, "Vispirms apstipriniet vārda lietojumu.");
        }

        @Test
        void requiresAReadyEntryDraft() {
            Review review = stubReviewForCompletion(ReviewType.ENTRY, null);
            review.setStage(ReviewStage.DRAFTING);

            assertCompletionRejected(review, "Saglabājiet šķirkļa melnrakstu ar vienu galveno leksēmu.");
        }

        @Test
        void requiresANewSense() {
            Review review = stubReviewForCompletion(ReviewType.SENSE, 99);

            assertCompletionRejected(review, "Pievienojiet melnrakstam vismaz vienu jaunu nozīmi.");
        }

        @Test
        void unapprovedCandidatesAndExistingSensesDoNotAllowCompletion() {
            Review review = stubReviewForCompletion(ReviewType.SENSE, 42);
            Sense candidate = new Sense(UUID.randomUUID(), review.getId(), "Priekšlikums", null, 1);
            Sense existing = new Sense(UUID.randomUUID(), review.getId(), "Esoša nozīme", 7, 2);
            when(senses.findAllByReviewIdOrderByOrderNoAscIdAsc(review.getId()))
                    .thenReturn(List.of(candidate, existing));

            assertCompletionRejected(review, "Pievienojiet melnrakstam vismaz vienu jaunu nozīmi.");
        }

        @Test
        void completesNewEntriesWithConfirmedUsageAndRequiredDrafts() {
            Review review = stubReviewForCompletion(ReviewType.ENTRY, null);
            review.setStage(ReviewStage.DRAFTING);
            when(entries.isReady(review.getId())).thenReturn(true);
            when(senses.findAllByReviewIdOrderByOrderNoAscIdAsc(review.getId()))
                    .thenReturn(List.of(createApprovedSense(review.getId())));

            assertThat(service.changeStatus(review.getId(),
                    new UpdateStatusRequest(ReviewStatus.COMPLETED), "reviewer").status())
                    .isEqualTo(ReviewStatus.COMPLETED);
        }

        @Test
        void completesNewSenseReviewsWithoutANewEntryDraft() {
            Review review = stubReviewForCompletion(ReviewType.SENSE, 42);
            when(senses.findAllByReviewIdOrderByOrderNoAscIdAsc(review.getId()))
                    .thenReturn(List.of(createApprovedSense(review.getId())));

            assertThat(service.changeStatus(review.getId(),
                    new UpdateStatusRequest(ReviewStatus.COMPLETED), "reviewer").status())
                    .isEqualTo(ReviewStatus.COMPLETED);
            verifyNoInteractions(entries);
        }

        @Test
        void readsAndOtherStatusChangesDoNotCheckDraftReadiness() {
            Review review = stubReviewForCompletion(ReviewType.ENTRY, null);
            when(reviews.findById(review.getId())).thenReturn(Optional.of(review));

            assertThat(service.findById(review.getId(), "reviewer").id()).isEqualTo(review.getId());
            assertThat(service.changeStatus(review.getId(),
                    new UpdateStatusRequest(ReviewStatus.NEEDS_EXPERT), "reviewer").status())
                    .isEqualTo(ReviewStatus.NEEDS_EXPERT);
            verifyNoInteractions(entries, senses);
        }

        private void assertCompletionRejected(Review review, String message) {
            assertThatThrownBy(() -> service.changeStatus(review.getId(),
                    new UpdateStatusRequest(ReviewStatus.COMPLETED), "reviewer"))
                    .isInstanceOf(ConflictException.class)
                    .hasMessage(message);
            assertThat(review.getStatus()).isEqualTo(ReviewStatus.IN_PROGRESS);
            assertThat(review.getLastStatusChangedBy()).isEqualTo("reviewer");
        }

        private Review stubReviewForCompletion(ReviewType type, Integer entryId) {
            Review review = new Review("vārds", ReviewStatus.IN_PROGRESS, "review01");
            review.setLastStatusChangedBy("reviewer");
            review.setAssignee("reviewer");
            review.setType(type);
            if (type == ReviewType.SENSE) review.setStage(ReviewStage.DRAFTING);
            review.setMatchedEntryId(entryId);
            when(reviews.findLockedById(review.getId())).thenReturn(Optional.of(review));
            return review;
        }
        private static Sense createApprovedSense(UUID reviewId) {
            Sense sense = new Sense(reviewId);
            sense.setApproved(true);
            return sense;
        }
    }

    @Nested
    class Creation {
        @Test
        void createsAReviewWithASixCharacterLowercaseAlphanumericId() {
            when(reviews.save(any(Review.class))).thenAnswer(call -> call.getArgument(0));

            Review created = service.createFromSuggestion("vārds", ReviewStatus.NEW);

            assertThat(created.getPublicId()).matches("[a-z0-9]{6}");
            assertThat(created.getReviewedTerm()).isEqualTo("vārds");
            assertThat(created.getStatus()).isEqualTo(ReviewStatus.NEW);
            assertThat(created.getLastStatusChangedBy()).isNull();
            verify(reviews).save(created);
        }

    }

    @Nested
    class UsageAssessment {
        private final Review review = new Review("vārds", ReviewStatus.NEW, "review01");

        @BeforeEach
        void setUp() {
            review.setStatus(ReviewStatus.IN_PROGRESS);
            review.setAssignee("editor");
            review.setType(ReviewType.ENTRY);
            review.setStage(ReviewStage.CHECKING_USAGE);
            when(reviews.findLockedById(review.getId())).thenReturn(Optional.of(review));
        }

        @ParameterizedTest
        @CsvSource({"USED, IN_PROGRESS", "NOT_CONFIRMED, INSUFFICIENT_DATA", "INVENTED, INVENTED"})
        void recordsTheUsageAssessment(UsageDecision decision, ReviewStatus status) {
            service.recordUsageDecision(review.getId(), new UsageDecisionRequest(decision, "Editor note"), "editor");

            assertThat(review.getStatus()).isEqualTo(status);
            assertThat(review.getUsageDecision()).isEqualTo(decision);
            assertThat(review.getUsageNote()).isEqualTo("Editor note");
            if (decision == UsageDecision.USED) {
                verify(entries).create(review.getId(), "editor");
            } else {
                verifyNoInteractions(entries);
            }
        }

        @ParameterizedTest
        @EnumSource(value = ReviewStatus.class, names = "IN_PROGRESS", mode = EnumSource.Mode.EXCLUDE)
        void pausedAndClosedReviewsRejectNewDecisions(ReviewStatus status) {
            review.setStatus(status);

            assertThatThrownBy(() -> service.recordUsageDecision(review.getId(),
                    new UsageDecisionRequest(UsageDecision.USED, null), "editor"))
                    .isInstanceOf(ConflictException.class);
            assertThat(review.getStatus()).isEqualTo(status);
            assertThat(review.getUsageDecision()).isNull();
            verifyNoInteractions(entries);
        }

        @Test
        void confirmsUsageForANewSenseWithoutCreatingAnEntry() {
            review.setType(ReviewType.SENSE);
            review.setMatchedEntryId(100);

            var result = service.recordUsageDecision(review.getId(),
                    new UsageDecisionRequest(UsageDecision.USED, null), "editor");

            assertThat(result.stage()).isEqualTo(ReviewStage.DRAFTING);
            verifyNoInteractions(entries);
        }
    }
}
