package lv.tezaurs.tip.review.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lv.tezaurs.tip.common.error.ConflictException;
import lv.tezaurs.tip.common.error.NotFoundException;
import lv.tezaurs.tip.entry.service.EntryService;
import lv.tezaurs.tip.example.service.ExampleService;
import lv.tezaurs.tip.review.dto.MeaningDecisionRequest;
import lv.tezaurs.tip.review.dto.ReviewResponse;
import lv.tezaurs.tip.review.dto.ReviewSort;
import lv.tezaurs.tip.review.dto.ReviewSuggestionResponse;
import lv.tezaurs.tip.review.dto.UpdateReviewTitleRequest;
import lv.tezaurs.tip.review.dto.UpdateReviewTypeRequest;
import lv.tezaurs.tip.review.dto.UsageDecisionRequest;
import lv.tezaurs.tip.review.entity.Review;
import lv.tezaurs.tip.review.entity.ReviewAction;
import lv.tezaurs.tip.review.entity.ReviewStage;
import lv.tezaurs.tip.review.entity.ReviewStatus;
import lv.tezaurs.tip.review.entity.ReviewSuggestion;
import lv.tezaurs.tip.review.entity.ReviewType;
import lv.tezaurs.tip.review.entity.UsageDecision;
import lv.tezaurs.tip.review.repository.ReviewHistoryRepository;
import lv.tezaurs.tip.review.repository.ReviewRepository;
import lv.tezaurs.tip.review.repository.ReviewSuggestionRepository;
import lv.tezaurs.tip.sense.service.SenseService;
import lv.tezaurs.tip.suggestion.entity.IncubatorSuggestion;
import lv.tezaurs.tip.tezaurs.service.TezaursService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;

class ReviewServiceTest {
    private static final int SUGGESTION_ID = 42;
    private static final int ENTRY_ID = 42;
    private static final int OTHER_ENTRY_ID = 99;

    private final ReviewRepository reviews = mock(ReviewRepository.class);
    private final ReviewHistoryRepository history = mock(ReviewHistoryRepository.class);
    private final ReviewSuggestionRepository reviewSuggestions = mock(ReviewSuggestionRepository.class);
    private final TezaursService tezaursEntries = mock(TezaursService.class);
    private final EntryService entries = mock(EntryService.class);
    private final ExampleService reviewExamples = mock(ExampleService.class);
    private final SenseService senses = mock(SenseService.class);
    private final ReviewAccessService reviewAccessService = new ReviewAccessService(reviews);
    private final ReviewHistoryService reviewHistory = new ReviewHistoryService(history, reviewAccessService);
    private final ReviewService service = new ReviewService(reviews, reviewHistory, reviewSuggestions, tezaursEntries,
            entries, senses, reviewExamples,
            reviewAccessService);

    // Saving a perēklis returns it unchanged, as the database would
    @BeforeEach
    void setUp() {
        when(reviews.save(any(Review.class))).thenAnswer(call -> call.getArgument(0));
    }

    @Nested
    class DuplicatesAndQueue {
        @ParameterizedTest
        @CsvSource({
                "NEW, COMPLETED",
                "COMPLETED, NEW",
                "IN_PROGRESS, NEW"
        })
        void rejectsDisallowedMergeStatuses(ReviewStatus sourceStatus, ReviewStatus targetStatus) {
            Review sourceReview = new Review("term", sourceStatus, "review01");
            Review target = new Review("term", targetStatus, "review02");
            ReviewSuggestion link = new ReviewSuggestion(createSuggestion(), sourceReview);
            when(reviews.findLockedById(sourceReview.getId())).thenReturn(Optional.of(sourceReview));
            when(reviews.findLockedById(target.getId())).thenReturn(Optional.of(target));
            UUID targetId = target.getId();
            List<UUID> sourceIds = List.of(sourceReview.getId());

            assertThatThrownBy(() -> service.mergeIntoReview(targetId, sourceIds, "editor"))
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
            List<UUID> sourceIds = List.of(sourceReview.getId());

            assertThatThrownBy(() -> service.mergeIntoReview(missingTargetId, sourceIds, "editor"))
                    .isInstanceOf(NotFoundException.class);

            assertThat(sourceReview.getSuggestions()).containsExactly(link);
            assertThat(link.getReview()).isSameAs(sourceReview);
            verify(reviewSuggestions, never()).flush();
            verify(reviews, never()).delete(any());
        }

        @Test
        void rejectsMergingAReviewIntoItself() {
            Review ongoing = createInProgressReview();
            when(reviews.findLockedById(ongoing.getId())).thenReturn(Optional.of(ongoing));
            UUID ongoingId = ongoing.getId();
            List<UUID> sourceIds = List.of(ongoingId);

            assertThatThrownBy(() -> service.mergeIntoReview(ongoingId, sourceIds, "editor"))
                    .isInstanceOf(ConflictException.class);

            verify(reviews, never()).delete(any());
            verify(reviewSuggestions, never()).save(any());
        }

        @ParameterizedTest
        @EnumSource(value = ReviewStatus.class, names = "COMPLETED", mode = EnumSource.Mode.EXCLUDE)
        void mergingPreservesTheDestinationStatus(ReviewStatus status) {
            Review sourceReview = new Review("term", ReviewStatus.NEW, "review01");
            new ReviewSuggestion(createSuggestion(), sourceReview);
            Review target = createInProgressReview();
            target.setType(ReviewType.SENSE);
            target.setMatchedEntryId(ENTRY_ID);
            target.setStatus(status);
            when(reviews.findLockedById(sourceReview.getId())).thenReturn(Optional.of(sourceReview));
            when(reviews.findLockedById(target.getId())).thenReturn(Optional.of(target));

            var result = service.mergeIntoReview(target.getId(), List.of(sourceReview.getId()), "editor");

            assertThat(result.status()).isEqualTo(status);
            assertThat(target.getMatchedEntryId()).isEqualTo(ENTRY_ID);
            assertThat(target.getType()).isEqualTo(ReviewType.SENSE);
            verify(reviews).delete(sourceReview);
        }

        @ParameterizedTest
        @EnumSource(value = ReviewStatus.class, names = {"NEW", "READY_FOR_REVIEW", "GARBAGE"})
        void mergesAllSuggestionsFromAnEligibleSource(ReviewStatus status) {
            Review preliminary = new Review("term", status, "review01");
            ReviewSuggestion link = new ReviewSuggestion(createSuggestion(), preliminary);
            ReviewSuggestion other = new ReviewSuggestion(new IncubatorSuggestion(43, "term", "definition"), preliminary);
            Review target = createInProgressReview();
            new ReviewSuggestion(new IncubatorSuggestion(44, "target", "definition"), target);
            when(reviews.findLockedById(preliminary.getId())).thenReturn(Optional.of(preliminary));
            when(reviews.findLockedById(target.getId())).thenReturn(Optional.of(target));

            var result = service.mergeIntoReview(target.getId(), List.of(preliminary.getId()), "editor");

            assertThat(result.sources()).extracting(ReviewSuggestionResponse::id).containsExactly(42, 43, 44);
            assertThat(link.getReview()).isSameAs(target);
            assertThat(other.getReview()).isSameAs(target);
            assertThat(preliminary.getSuggestions()).isEmpty();
            assertThat(target.getStatus()).isEqualTo(ReviewStatus.IN_PROGRESS);
            assertThat(target.getType()).isEqualTo(ReviewType.UNKNOWN);
            var order = inOrder(reviewSuggestions, reviews);
            order.verify(reviewSuggestions).flush();
            order.verify(reviews).delete(preliminary);
        }

        @Test
        void listsReviewsWithTheirSuggestionCounts() {
            Review review = new Review("term", ReviewStatus.READY_FOR_REVIEW, "review01");
            new ReviewSuggestion(new IncubatorSuggestion(1, "term", "one meaning"), review);
            new ReviewSuggestion(new IncubatorSuggestion(2, "term", "another meaning"), review);
            when(reviews.findForReviewQueue(
                    eq(ReviewStatus.READY_FOR_REVIEW),
                    eq(List.of(ReviewType.values())),
                    isNull(),
                    eq("term"), any(Pageable.class)))
                    .thenReturn(new PageImpl<>(List.of(review)));

            var page = service.list(ReviewStatus.READY_FOR_REVIEW, null, null,
                    " term ", 0, 20, ReviewSort.NEWEST);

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
            review.setAssignee("editor");
            ReviewSuggestion detached = new ReviewSuggestion(createSuggestion(), review);
            ReviewSuggestion retained = new ReviewSuggestion(new IncubatorSuggestion(43, "other", "definition"), review);
            review.setType(ReviewType.SENSE);
            review.setMatchedEntryId(ENTRY_ID);
            when(reviews.findLockedById(review.getId())).thenReturn(Optional.of(review));

            var response = service.moveSuggestionToNewReview(review.getId(), SUGGESTION_ID, "editor");

            assertThat(response.sources()).extracting(ReviewSuggestionResponse::id).containsExactly(43);
            assertThat(review.getSuggestions()).containsExactly(retained);
            assertThat(review.getStatus()).isEqualTo(ReviewStatus.IN_PROGRESS);
            assertThat(review.getMatchedEntryId()).isEqualTo(ENTRY_ID);
            Review newReview = detached.getReview();
            assertThat(newReview.getPublicId()).matches("[a-z0-9]{6}");
            assertThat(newReview).isNotSameAs(review);
            assertThat(newReview.getStatus()).isEqualTo(ReviewStatus.NEW);
            assertThat(newReview.getSuggestions()).containsExactly(detached);
            verify(reviews).save(newReview);
            verify(reviewSuggestions, never()).delete(any());
            verify(reviews, never()).delete(any());
        }

        @Test
        void rejectsDetachingTheLastSuggestionOrASuggestionFromAnotherReview() {
            Review review = createInProgressReview();
            review.setAssignee("editor");
            new ReviewSuggestion(createSuggestion(), review);
            when(reviews.findLockedById(review.getId())).thenReturn(Optional.of(review));
            UUID reviewId = review.getId();

            assertThatThrownBy(() -> service.moveSuggestionToNewReview(reviewId, SUGGESTION_ID, "editor"))
                    .isInstanceOf(ConflictException.class);
            assertThatThrownBy(() -> service.moveSuggestionToNewReview(reviewId, SUGGESTION_ID + 1, "editor"))
                    .isInstanceOf(NotFoundException.class);
            assertThat(review.getSuggestions()).hasSize(1);
            verify(reviewSuggestions, never()).delete(any());
        }

        @Test
        void rejectsDetachingFromAClosedReview() {
            Review review = new Review("term", ReviewStatus.COMPLETED, "review01");
            review.setAssignee("owner");
            new ReviewSuggestion(createSuggestion(), review);
            new ReviewSuggestion(new IncubatorSuggestion(43, "other", "definition"), review);
            when(reviews.findLockedById(review.getId())).thenReturn(Optional.of(review));
            UUID reviewId = review.getId();

            assertThatThrownBy(() -> service.moveSuggestionToNewReview(reviewId, SUGGESTION_ID, "owner"))
                    .isInstanceOf(ConflictException.class);
            assertThat(review.getSuggestions()).hasSize(2);
        }

        // Helpers

        // The suggestion with SUGGESTION_ID
        private static IncubatorSuggestion createSuggestion() {
            return new IncubatorSuggestion(SUGGESTION_ID, "term", "definition");
        }

        // An in-progress perēklis without an assignee
        private static Review createInProgressReview() {
            return new Review("term", ReviewStatus.IN_PROGRESS, "review01");
        }
    }

    @Nested
    class Workflow {
        @Test
        void usageCannotBeDecidedBeforeTheMeaningCheck() {
            Review review = createAssignedReview();
            changeReviewType(review, ReviewType.SENSE, ENTRY_ID, "reviewer");

            assertThatThrownBy(() -> saveUsageDecision(review, UsageDecision.USED, "reviewer"))
                    .isInstanceOf(ConflictException.class);
            assertThat(review.getUsageDecision()).isNull();
        }

        @Test
        void selectingTheSameEntryAgainKeepsTheMeaningCheck() {
            Review review = createAssignedReview();
            changeReviewType(review, ReviewType.SENSE, ENTRY_ID, "reviewer");
            service.recordTezaursMeaningCheck(review.getId(), new MeaningDecisionRequest(false), "reviewer");

            var response = service.changeType(review.getId(),
                    new UpdateReviewTypeRequest(ReviewType.SENSE, ENTRY_ID), "reviewer");

            assertThat(response.meaningAlreadyExists()).isFalse();
            assertThat(response.stage()).isEqualTo(ReviewStage.CHECKING_USAGE);
            verifyNoInteractions(reviewExamples, entries, senses);
        }

        @Test
        void queuedReviewsCanBeTakenWithoutReplacingAnExistingReviewer() {
            Review review = new Review("vārds", ReviewStatus.READY_FOR_REVIEW, "review01");

            when(reviews.findByPublicId(review.getPublicId())).thenReturn(Optional.of(review));
            assertThat(service.findByPublicId(review.getPublicId(), "mikus").allowedActions())
                    .contains(ReviewAction.TAKE, ReviewAction.DISCARD);
            assertThat(service.findByPublicId(review.getPublicId(), null).allowedActions()).isEmpty();

            var claimed = changeReviewStatus(review, ReviewAction.TAKE, "mikus");
            assertThat(claimed.allowedActions())
                    .contains(ReviewAction.RELEASE, ReviewAction.DISCARD)
                    .doesNotContain(ReviewAction.TAKE);
            assertThat(service.findByPublicId(review.getPublicId(), "laura").allowedActions())
                    .doesNotContain(ReviewAction.TAKE, ReviewAction.RELEASE, ReviewAction.DISCARD);

            assertThatThrownBy(() -> changeReviewStatus(review, ReviewAction.TAKE, "laura"))
                    .isInstanceOf(ConflictException.class);

            assertThat(review.getStatus()).isEqualTo(ReviewStatus.IN_PROGRESS);
            assertThat(review.getAssignee()).isEqualTo("mikus");
        }

        @Test
        void recordsReviewData() {
            Review review = createAssignedReview();
            updateReviewTitle(review, "corrected");
            changeReviewType(review, ReviewType.SENSE, ENTRY_ID, "reviewer");

            assertThat(review.getReviewedTerm()).isEqualTo("corrected");
            assertThat(review.getType()).isEqualTo(ReviewType.SENSE);
        }

        @Test
        void closingASenseReviewAsAlreadyExistingKeepsItsTargetEntry() {
            Review review = createAssignedReview();
            changeReviewType(review, ReviewType.SENSE, ENTRY_ID, "reviewer");

            service.recordTezaursMeaningCheck(review.getId(), new MeaningDecisionRequest(true), "reviewer");

            assertThat(review.getStatus()).isEqualTo(ReviewStatus.ALREADY_EXISTS);
            assertThat(review.getAssignee()).isNull();
            assertThat(review.getType()).isEqualTo(ReviewType.SENSE);
            assertThat(review.getMatchedEntryId()).isEqualTo(ENTRY_ID);
        }

        @Test
        void cannotCloseAsAlreadyExistingWhenTheSelectedEntryNoLongerExists() {
            Review review = createAssignedReview();
            changeReviewType(review, ReviewType.SENSE, ENTRY_ID, "reviewer");
            when(tezaursEntries.entryExists(ENTRY_ID)).thenReturn(false);
            UUID reviewId = review.getId();
            var meaningExists = new MeaningDecisionRequest(true);

            assertThatThrownBy(() -> service.recordTezaursMeaningCheck(reviewId, meaningExists, "reviewer"))
                    .isInstanceOf(ConflictException.class);

            assertThat(review.getStatus()).isEqualTo(ReviewStatus.IN_PROGRESS);
            assertThat(review.getType()).isEqualTo(ReviewType.SENSE);
            assertThat(review.getMatchedEntryId()).isEqualTo(ENTRY_ID);
        }

        @Test
        void closingAsAlreadyExistingStillRequiresAMatchingEntry() {
            Review review = createAssignedReview();
            changeReviewType(review, ReviewType.ENTRY, null, "reviewer");
            saveUsageDecision(review, UsageDecision.USED, "reviewer");
            UUID reviewId = review.getId();
            var meaningExists = new MeaningDecisionRequest(true);

            assertThatThrownBy(() -> service.recordTezaursMeaningCheck(reviewId, meaningExists, "reviewer"))
                    .isInstanceOf(ConflictException.class);
            assertThat(review.getStatus()).isEqualTo(ReviewStatus.IN_PROGRESS);
            assertThat(review.getType()).isEqualTo(ReviewType.ENTRY);
        }

        // A new entry has no matched entry; a new sense needs one
        @ParameterizedTest
        @CsvSource(delimiter = '|', nullValues = "null", textBlock = """
                # type  | entry
                ENTRY   | 42
                SENSE   | null
                UNKNOWN | 42
                null    | null
                """)
        void rejectsATypeThatDoesNotMatchTheEntryChoice(ReviewType type, Integer entryId) {
            Review review = createAssignedReview();

            assertThatThrownBy(() -> changeReviewType(review, type, entryId, "reviewer"))
                    .isInstanceOf(ConflictException.class);
            assertThat(review.getType()).isEqualTo(ReviewType.UNKNOWN);
            assertThat(review.getMatchedEntryId()).isNull();
        }

        @Test
        void changingTheEntryDeletesTheDraftedWork() {
            Review review = createAssignedReview();
            changeReviewType(review, ReviewType.SENSE, ENTRY_ID, "reviewer");

            changeReviewType(review, ReviewType.SENSE, OTHER_ENTRY_ID, "reviewer");

            verify(reviewExamples).deleteExamplesForReview(review.getId());
            verify(senses).deleteSensesForReview(review.getId());
            verify(entries).deleteDraftForReview(review.getId());
            assertThat(review.getMatchedEntryId()).isEqualTo(OTHER_ENTRY_ID);
        }

        @Test
        void requiresResumingBeforeChangingTheTezaursCheck() {
            Review review = createAssignedReview();
            review.setType(ReviewType.ENTRY);
            review.setStatus(ReviewStatus.ALREADY_EXISTS);

            assertThatThrownBy(() -> changeReviewType(review, ReviewType.SENSE, ENTRY_ID, "reviewer"))
                    .isInstanceOf(ConflictException.class);
            assertThat(review.getStatus()).isEqualTo(ReviewStatus.ALREADY_EXISTS);
            assertThat(review.getType()).isEqualTo(ReviewType.ENTRY);
            assertThat(review.getMatchedEntryId()).isNull();
            verifyNoInteractions(reviewExamples, senses, entries);
        }

        @Test
        void requiresResumingBeforeChangingTheTitle() {
            Review review = createAssignedReview();
            review.setStatus(ReviewStatus.ALREADY_EXISTS);

            assertThatThrownBy(() -> updateReviewTitle(review, "changed"))
                    .isInstanceOf(ConflictException.class);
            assertThat(review.getReviewedTerm()).isEqualTo("submitted");
        }

        @ParameterizedTest
        @EnumSource(value = ReviewAction.class, names = {"RELEASE", "DISCARD", "COMPLETE"})
        void clearsAssignmentWhenLeavingInProgress(ReviewAction action) {
            Review review = createAssignedReview();
            changeReviewType(review, ReviewType.SENSE, ENTRY_ID, "reviewer");
            service.recordTezaursMeaningCheck(review.getId(), new MeaningDecisionRequest(false), "reviewer");
            saveUsageDecision(review, UsageDecision.USED, "reviewer");

            when(senses.hasApprovedDraft(review.getId())).thenReturn(true);
            review.setAssignee("editor");
            review.setEditingLocked(true);
            changeReviewStatus(review, action, "editor");

            assertThat(review.getStatus()).isNotEqualTo(ReviewStatus.IN_PROGRESS);
            assertThat(review.getAssignee()).isNull();
            assertThat(review.isEditingLocked()).isFalse();
        }

        @Test
        void canStartOverAfterTrashingAReview() {
            Review review = createAssignedReview();
            changeReviewType(review, ReviewType.ENTRY, null, "reviewer");
            saveUsageDecision(review, UsageDecision.USED, "reviewer");

            var trashed = changeReviewStatus(review, ReviewAction.DISCARD, "reviewer");

            assertThat(trashed.type()).isEqualTo(ReviewType.UNKNOWN);
            assertThat(trashed.stage()).isNull();
            assertThat(trashed.usageDecision()).isNull();
            verify(reviewExamples).deleteExamplesForReview(review.getId());
            verify(senses).deleteSensesForReview(review.getId());
            verify(entries).deleteDraftForReview(review.getId());

            var restored = changeReviewStatus(review, ReviewAction.MARK_READY, "reviewer");

            assertThat(restored.status()).isEqualTo(ReviewStatus.READY_FOR_REVIEW);
            assertThat(restored.stage()).isNull();

            changeReviewStatus(review, ReviewAction.TAKE, "reviewer");

            assertThat(review.getStage()).isEqualTo(ReviewStage.CHECKING_TEZAURS);
        }

        @ParameterizedTest
        @EnumSource(value = UsageDecision.class, names = {"NOT_CONFIRMED", "INVENTED"})
        void usageDecisionCanChangeAfterResumingAPausedReview(UsageDecision previousDecision) {
            Review review = createAssignedReview();
            changeReviewType(review, ReviewType.ENTRY, null, "reviewer");
            saveUsageDecision(review, previousDecision, "reviewer");
            changeReviewStatus(review, ReviewAction.TAKE, "editor");

            saveUsageDecision(review, UsageDecision.USED, "editor");

            assertThat(review.getStatus()).isEqualTo(ReviewStatus.IN_PROGRESS);
            assertThat(review.getUsageDecision()).isEqualTo(UsageDecision.USED);
        }

        @Test
        void unlockedReviewAllowsTitleEditsButReservesDecisionsForTheAssignee() {
            Review review = createAssignedReview();
            changeReviewType(review, ReviewType.SENSE, ENTRY_ID, "reviewer");
            UUID reviewId = review.getId();
            var meaningExists = new MeaningDecisionRequest(true);

            updateReviewTitle(review, "corrected");
            assertThat(review.getReviewedTerm()).isEqualTo("corrected");
            assertThatThrownBy(() -> changeReviewStatus(review, ReviewAction.RELEASE, "editor"))
                    .isInstanceOf(ConflictException.class);
            assertThatThrownBy(() -> service.recordTezaursMeaningCheck(reviewId, meaningExists, "editor"))
                    .isInstanceOf(ConflictException.class);
            assertThatThrownBy(() -> saveUsageDecision(review, UsageDecision.INVENTED, "editor"))
                    .isInstanceOf(ConflictException.class);
            assertThat(review.getStatus()).isEqualTo(ReviewStatus.IN_PROGRESS);
            assertThat(review.getAssignee()).isEqualTo("reviewer");
        }

        @ParameterizedTest
        @CsvSource({
                "READY_FOR_REVIEW, USED", "NEEDS_EXPERT, USED", "ALREADY_EXISTS, USED",
                "INSUFFICIENT_DATA, NOT_CONFIRMED", "INVENTED, INVENTED"
        })
        void resumingPreservesTheUsageAssessment(ReviewStatus status, UsageDecision decision) {
            Review review = createAssignedReview();
            review.setType(ReviewType.ENTRY);
            review.setStage(ReviewStage.CHECKING_USAGE);
            saveUsageDecision(review, decision, "reviewer");
            review.setStatus(status);
            review.setAssignee(null);

            changeReviewStatus(review, ReviewAction.TAKE, "editor");

            assertThat(review.getUsageDecision()).isEqualTo(decision);
        }

        // Helpers

        // The mocked repository returns this perēklis
        private void stubReviewLookup(Review review) {
            when(reviews.findLockedById(review.getId())).thenReturn(Optional.of(review));
        }

        // An in-progress perēklis assigned to "reviewer", found by the mocked repository
        private Review createAssignedReview() {
            Review review = new Review("submitted", ReviewStatus.IN_PROGRESS, "review01");
            review.setAssignee("reviewer");
            stubReviewLookup(review);
            return review;
        }

        // Runs a status action (take, release, …) as the given user
        private ReviewResponse changeReviewStatus(Review review, ReviewAction action, String username) {
            stubReviewLookup(review);
            return switch (action) {
                case TAKE -> service.take(review.getId(), username);
                case RELEASE -> service.release(review.getId(), username);
                case MARK_READY -> service.markReady(review.getId(), username);
                case DISCARD -> service.discard(review.getId(), username);
                case COMPLETE -> service.completeReview(review.getId(), ReviewStatus.COMPLETED, null, username);
                default -> throw new IllegalArgumentException(action + " does not change the status.");
            };
        }

        // Saves the dictionary check: a new entry, a new sense of an entry, or a contradictory choice
        private void changeReviewType(Review review, ReviewType type, Integer entryId, String username) {
            stubReviewLookup(review);
            if (entryId != null) {
                when(tezaursEntries.entryExists(entryId)).thenReturn(true);
            }
            service.changeType(review.getId(),
                    new UpdateReviewTypeRequest(type, entryId), username);
        }

        // Saves the answer of the usage check
        private void saveUsageDecision(Review review, UsageDecision decision, String username) {
            stubReviewLookup(review);
            service.recordUsageDecision(review.getId(),
                    new UsageDecisionRequest(decision), username);
        }

        // Renames the perēklis as "editor"
        private void updateReviewTitle(Review review, String title) {
            stubReviewLookup(review);
            service.updateTitle(review.getId(), new UpdateReviewTitleRequest(title), "editor");
        }
    }

    @Nested
    class Completion {
        // A new entry needs a ready entry draft; both types need an approved new sense
        @ParameterizedTest
        @EnumSource(value = ReviewType.class, names = {"ENTRY", "SENSE"})
        void rejectsCompletionWithoutTheRequiredDraft(ReviewType type) {
            Review review = stubReviewForCompletion(type);
            review.setStage(ReviewStage.DRAFTING);
            UUID reviewId = review.getId();

            assertThatThrownBy(() -> service.completeReview(reviewId, ReviewStatus.COMPLETED, null, "reviewer"))
                    .isInstanceOf(ConflictException.class);
            assertThat(review.getStatus()).isEqualTo(ReviewStatus.IN_PROGRESS);
        }

        @Test
        void completesNewEntriesWithConfirmedUsageAndRequiredDrafts() {
            Review review = stubReviewForCompletion(ReviewType.ENTRY);
            review.setStage(ReviewStage.DRAFTING);
            when(entries.isReady(review.getId())).thenReturn(true);
            when(senses.hasApprovedDraft(review.getId())).thenReturn(true);

            assertThat(service.completeReview(review.getId(), ReviewStatus.COMPLETED, null, "reviewer").status())
                    .isEqualTo(ReviewStatus.COMPLETED);
        }

        @Test
        void completesNewSenseReviewsWithoutANewEntryDraft() {
            Review review = stubReviewForCompletion(ReviewType.SENSE);
            when(senses.hasApprovedDraft(review.getId())).thenReturn(true);

            assertThat(service.completeReview(review.getId(), ReviewStatus.COMPLETED, null, "reviewer").status())
                    .isEqualTo(ReviewStatus.COMPLETED);
            verifyNoInteractions(entries);
        }

        @Test
        void readsAndOtherStatusChangesDoNotCheckDraftReadiness() {
            Review review = stubReviewForCompletion(ReviewType.ENTRY);
            review.setStage(ReviewStage.DRAFTING);
            when(reviews.findByPublicId(review.getPublicId())).thenReturn(Optional.of(review));

            assertThat(service.findByPublicId(review.getPublicId(), "reviewer").id()).isEqualTo(review.getId());
            assertThat(service.completeReview(review.getId(), ReviewStatus.NEEDS_EXPERT, null, "reviewer").status())
                    .isEqualTo(ReviewStatus.NEEDS_EXPERT);
            verifyNoInteractions(entries, senses);
        }

        @Test
        void finishingSavesTheTrimmedCompletionNote() {
            Review review = stubReviewForCompletion(ReviewType.ENTRY);
            review.setStage(ReviewStage.DRAFTING);

            service.completeReview(review.getId(), ReviewStatus.NEEDS_EXPERT, " Vajag pārbaudīt. ", "reviewer");

            assertThat(review.getCompletionNote()).isEqualTo("Vajag pārbaudīt.");
        }

        // Helpers

        // An in-progress perēklis of this type assigned to "reviewer"; a new sense one already has its entry and
        // is drafting
        private Review stubReviewForCompletion(ReviewType type) {
            Review review = new Review("vārds", ReviewStatus.IN_PROGRESS, "review01");
            review.setAssignee("reviewer");
            review.setType(type);
            if (type == ReviewType.SENSE) {
                review.setMatchedEntryId(ENTRY_ID);
                review.setStage(ReviewStage.DRAFTING);
            }
            when(reviews.findLockedById(review.getId())).thenReturn(Optional.of(review));
            return review;
        }
    }

    @Nested
    class Creation {
        @Test
        void createsAReviewWithASixCharacterLowercaseAlphanumericId() {
            var suggestion = new IncubatorSuggestion(SUGGESTION_ID, "vārds", "skaidrojums");

            service.createFromSuggestion(suggestion.getLemma(), ReviewStatus.NEW, suggestion);

            var link = ArgumentCaptor.forClass(ReviewSuggestion.class);
            verify(reviewSuggestions).save(link.capture());
            Review created = link.getValue().getReview();
            assertThat(link.getValue().getSourceSuggestion()).isSameAs(suggestion);

            assertThat(created.getPublicId()).matches("[a-z0-9]{6}");
            assertThat(created.getReviewedTerm()).isEqualTo("vārds");
            assertThat(created.getStatus()).isEqualTo(ReviewStatus.NEW);
            verify(reviews).save(created);
        }
    }

    @Nested
    class UsageAssessment {
        private final Review review = new Review("vārds", ReviewStatus.NEW, "review01");

        // A new entry perēklis in progress at the usage check, assigned to "editor"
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
            service.recordUsageDecision(review.getId(), new UsageDecisionRequest(decision), "editor");

            assertThat(review.getStatus()).isEqualTo(status);
            assertThat(review.getUsageDecision()).isEqualTo(decision);
            if (decision == UsageDecision.USED) {
                verify(entries).ensureDraftExists(review.getId(), "editor");
            } else {
                verifyNoInteractions(entries);
            }
        }

        @Test
        void repeatingUsedDecisionDoesNotInitializeTheDraftAgain() {
            review.setStage(ReviewStage.DRAFTING);

            service.recordUsageDecision(review.getId(), new UsageDecisionRequest(UsageDecision.USED), "editor");

            verifyNoInteractions(entries, senses);
        }

        @Test
        void pausedReviewsRejectNewDecisions() {
            review.setStatus(ReviewStatus.NEEDS_EXPERT);
            UUID reviewId = review.getId();
            var used = new UsageDecisionRequest(UsageDecision.USED);

            assertThatThrownBy(() -> service.recordUsageDecision(reviewId, used, "editor"))
                    .isInstanceOf(ConflictException.class);
            assertThat(review.getStatus()).isEqualTo(ReviewStatus.NEEDS_EXPERT);
            assertThat(review.getUsageDecision()).isNull();
            verifyNoInteractions(entries);
        }

        @Test
        void confirmsUsageForANewSenseWithoutCreatingAnEntry() {
            review.setType(ReviewType.SENSE);
            review.setMatchedEntryId(ENTRY_ID);

            var result = service.recordUsageDecision(review.getId(),
                    new UsageDecisionRequest(UsageDecision.USED), "editor");

            assertThat(result.stage()).isEqualTo(ReviewStage.DRAFTING);
            verifyNoInteractions(entries);
        }
    }
}
