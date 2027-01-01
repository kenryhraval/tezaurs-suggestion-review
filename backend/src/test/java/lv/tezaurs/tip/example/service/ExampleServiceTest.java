package lv.tezaurs.tip.example.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lv.tezaurs.tip.common.error.ConflictException;
import lv.tezaurs.tip.common.error.NotFoundException;
import lv.tezaurs.tip.common.util.CorpusTextFormatter;
import lv.tezaurs.tip.corpus.dto.Corpus;
import lv.tezaurs.tip.example.dto.ExampleResponse;
import lv.tezaurs.tip.example.dto.SaveExampleRequest;
import lv.tezaurs.tip.example.dto.UpdateExampleRequest;
import lv.tezaurs.tip.example.entity.Example;
import lv.tezaurs.tip.example.entity.ExampleSource;
import lv.tezaurs.tip.example.repository.ExampleRepository;
import lv.tezaurs.tip.review.entity.Review;
import lv.tezaurs.tip.review.entity.ReviewStage;
import lv.tezaurs.tip.review.entity.ReviewStatus;
import lv.tezaurs.tip.review.entity.ReviewType;
import lv.tezaurs.tip.review.repository.ReviewRepository;
import lv.tezaurs.tip.review.service.ReviewAccessService;
import lv.tezaurs.tip.sense.entity.Sense;
import lv.tezaurs.tip.sense.repository.SenseRepository;
import lv.tezaurs.tip.sense.service.SenseLookupService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class ExampleServiceTest {
    private final ReviewRepository reviews = mock(ReviewRepository.class);
    private final ExampleRepository exampleRepository = mock(ExampleRepository.class);
    private final SenseRepository senseRepository = mock(SenseRepository.class);
    private final ExampleService service = new ExampleService(exampleRepository, new SenseLookupService(senseRepository),
            new ReviewAccessService(reviews));
    private Review review;

    // A new entry perēklis in progress at the drafting stage; saving an example returns it unchanged
    @BeforeEach
    void prepareReview() {
        review = new Review("vārds", ReviewStatus.IN_PROGRESS, "review01");
        review.setType(ReviewType.ENTRY);
        review.setStage(ReviewStage.DRAFTING);
        review.setMatchedEntryId(null);
        when(reviews.findById(review.getId())).thenReturn(Optional.of(review));
        when(reviews.findLockedById(review.getId())).thenReturn(Optional.of(review));
        when(exampleRepository.save(any())).thenAnswer(call -> call.getArgument(0));
    }

    @Test
    void deletesUnapprovedExamplesFromTheChosenCorpusDuringUsageCheck() {
        review.setStage(ReviewStage.CHECKING_USAGE);
        service.deleteUnapprovedExamplesBySource(review.getId(), Corpus.LVK2022, "editor");

        verify(exampleRepository).deleteUnapprovedBySource(review.getId(), ExampleSource.CORPUS, Corpus.LVK2022);
    }

    @Test
    void rejectsBulkRemovalFromClosedReviews() {
        review.setStatus(ReviewStatus.NEEDS_EXPERT);
        UUID reviewId = review.getId();

        assertThatThrownBy(() -> service.deleteUnapprovedExamplesBySource(reviewId, Corpus.LVK2022, "editor"))
                .isInstanceOf(ConflictException.class);
        verify(exampleRepository, never()).deleteUnapprovedBySource(any(), any(), any());
    }

    @Test
    void batchSavingReusesExistingOccurrencesAndKeepsSourceMetadata() {
        var request = new SaveExampleRequest(ExampleSource.CORPUS, Corpus.LVK2022, 123L,
                "vārds", "Piemērs", "https://korpuss.lv/search", "Avots", null, null);
        Example existing = ExampleService.createExample(review.getId(), request);
        when(exampleRepository.findByReviewIdAndCorpusAndTokenNumber(review.getId(), Corpus.LVK2022, 123L))
                .thenReturn(Optional.of(existing));
        when(exampleRepository.countByReviewId(review.getId())).thenReturn(4_999L);

        var responses = service.saveExamples(review.getId(), List.of(request, createExternalExampleRequest("https://example.com")),
                "user");

        assertThat(responses).hasSize(2);
        assertThat(responses.getFirst().id()).isEqualTo(existing.getId());
        assertThat(responses.getFirst().reference()).isEqualTo("Avots");
        verify(exampleRepository, times(1)).save(any());
    }

    @Test
    void batchSavingChecksTheReviewLimitAcrossNewExamples() {
        when(exampleRepository.countByReviewId(review.getId())).thenReturn(4_999L);

        UUID reviewId = review.getId();
        var twoNewExamples = List.of(
                createExternalExampleRequest("https://example.com/first"),
                createExternalExampleRequest("https://example.com/second"));

        // Only one more example fits under the limit of 5000
        assertThatThrownBy(() -> service.saveExamples(reviewId, twoNewExamples, "user"))
                .isInstanceOf(ConflictException.class);

        verify(exampleRepository).save(any());
    }

    @Test
    void rejectsSavingExamplesWhenAnotherEditorLockedTheReview() {
        review.setAssignee("reviewer");
        review.setEditingLocked(true);
        UUID reviewId = review.getId();
        var requests = List.of(new SaveExampleRequest(ExampleSource.CORPUS, Corpus.LVK2022, 123L,
                "vārds", "Piemērs", null, null, null, null));

        assertThatThrownBy(() -> service.saveExamples(reviewId, requests, "user"))
                .isInstanceOf(ConflictException.class);
        verify(exampleRepository, never()).save(any());
    }

    @Test
    void displaysSavedCorpusCitationsWithoutMarkupAndPreservesTheStoredText() {
        var request = new SaveExampleRequest(ExampleSource.CORPUS, Corpus.LVK2022, 123L,
                "vārds", "<p>Pirmais.</p><p>Otrais &amp; trešais.</p>",
                "https://korpuss.lv", null, null, null);
        Example saved = ExampleService.createExample(review.getId(), request);
        givenSavedExample(saved);

        assertThat(getFirstExamplePage()).singleElement().satisfies(response ->
                assertThat(response.citation()).isEqualTo("Pirmais. Otrais & trešais."));
        assertThat(saved.getCitation()).isEqualTo(request.citation());
        assertThat(CorpusTextFormatter.format("2 < 5; &lt;vārds&gt;")).isEqualTo("2 < 5; <vārds>");
    }

    @Test
    void preservesTheExactCorpusMatchWhenReloadingSavedExamples() {
        var request = new SaveExampleRequest(ExampleSource.CORPUS, Corpus.LVK2022, 123L,
                "lemt", "Viņi lemj šodien.", "https://korpuss.lv", null, 5, 9);
        Example saved = ExampleService.createExample(review.getId(), request);
        givenSavedExample(saved);

        assertThat(getFirstExamplePage()).singleElement().satisfies(response -> {
            assertThat(response.citation().substring(response.matchStart(), response.matchEnd())).isEqualTo("lemj");
        });
    }

    @Test
    void rejectsHighlightBoundariesOutsideTheSavedCitation() {
        UUID reviewId = review.getId();
        var requests = List.of(new SaveExampleRequest(ExampleSource.CORPUS, Corpus.LVK2022, 123L,
                "lemt", "Viņi lemj.", "https://korpuss.lv", null, 5, 100));

        assertThatThrownBy(() -> service.saveExamples(reviewId, requests, "user"))
                .isInstanceOf(ConflictException.class);
        verify(exampleRepository, never()).save(any());
    }

    @Test
    void cannotDeleteAnExampleOutsideTheReview() {
        UUID reviewId = review.getId();
        UUID otherExampleId = UUID.randomUUID();

        assertThatThrownBy(() -> service.deleteExample(reviewId, otherExampleId, "editor"))
                .isInstanceOf(NotFoundException.class);

        verify(exampleRepository, never()).delete(any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"javascript:alert(1)", "https://", "bad url", "file:///tmp/example"})
    void rejectsUnsafeSourceUrls(String url) {
        UUID reviewId = review.getId();
        var requests = List.of(createExternalExampleRequest(url));

        assertThatThrownBy(() -> service.saveExamples(reviewId, requests, "user"))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    void rejectsInconsistentCorpusMetadata() {
        UUID reviewId = review.getId();
        // A corpus example without its corpus
        var corpusWithoutCorpus = List.of(new SaveExampleRequest(
                ExampleSource.CORPUS, null, null, "vārds", "citāts", "https://example.com", null, null, null));
        // An example from another source that names a corpus
        var externalWithCorpus = List.of(new SaveExampleRequest(
                ExampleSource.EXTERNAL, Corpus.LVK2022, null, "vārds", "citāts", "https://example.com", null, null, null));

        assertThatThrownBy(() -> service.saveExamples(reviewId, corpusWithoutCorpus, "user"))
                .isInstanceOf(ConflictException.class);
        assertThatThrownBy(() -> service.saveExamples(reviewId, externalWithCorpus, "user"))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    void distinguishesCorpusOccurrencesByTokenNumber() {
        var existingRequest = new SaveExampleRequest(ExampleSource.CORPUS, Corpus.LVK2022, 123L,
                "vārds", "Tas pats teikums.", "https://example.com", null, null, null);
        var otherRequest = new SaveExampleRequest(ExampleSource.CORPUS, Corpus.LVK2022, 456L,
                "vārds", "Tas pats teikums.", "https://example.com", null, null, null);
        var existing = ExampleService.createExample(review.getId(), existingRequest);
        when(exampleRepository.findByReviewIdAndCorpusAndTokenNumber(review.getId(), Corpus.LVK2022, 123L))
                .thenReturn(Optional.of(existing));

        assertThat(service.saveExamples(review.getId(), List.of(existingRequest), "user").getFirst().id()).isEqualTo(existing.getId());
        assertThat(service.saveExamples(review.getId(), List.of(otherRequest), "user").getFirst().id()).isNotEqualTo(existing.getId());
        verify(exampleRepository).save(any());
    }

    @Test
    void canApproveAnExampleForAnExistingSenseDuringUsageCheck() {
        review.setStage(ReviewStage.CHECKING_USAGE);
        Example example = savedExternalExample();
        Sense dictionarySense = new Sense(UUID.randomUUID(), review.getId(), "Esoša nozīme", 7, 1);
        when(senseRepository.findByIdAndReviewId(dictionarySense.getId(), review.getId()))
                .thenReturn(Optional.of(dictionarySense));
        ExampleService.assignToSense(example, dictionarySense);

        service.updateExample(review.getId(), example.getId(), new UpdateExampleRequest(dictionarySense.getId(), true), "editor");

        assertThat(example.getSense()).isSameAs(dictionarySense);
        assertThat(example.isApproved()).isTrue();
    }

    @Test
    void approvingAnExampleRequiresASense() {
        Example example = savedExternalExample();
        UUID reviewId = review.getId();
        var approvalWithoutSense = new UpdateExampleRequest(null, true);

        assertThatThrownBy(() -> service.updateExample(reviewId, example.getId(), approvalWithoutSense, "editor"))
                .isInstanceOf(ConflictException.class);
        assertThat(example.isApproved()).isFalse();
    }

    @Test
    void approvingAnExampleLeavesItsSenseUnapproved() {
        Example example = savedExternalExample();
        Sense sense = new Sense(review.getId());
        when(senseRepository.findByIdAndReviewId(sense.getId(), review.getId())).thenReturn(Optional.of(sense));
        ExampleService.assignToSense(example, sense);

        service.updateExample(review.getId(), example.getId(), new UpdateExampleRequest(sense.getId(), true), "editor");

        assertThat(example.isApproved()).isTrue();
        assertThat(sense.isApproved()).isFalse();
    }

    @Test
    void approvedExamplesCannotBeDeleted() {
        Example example = savedExternalExample();
        example.setApproved(true);
        UUID reviewId = review.getId();
        UUID exampleId = example.getId();

        assertThatThrownBy(() -> service.deleteExample(reviewId, exampleId, "editor"))
                .isInstanceOf(ConflictException.class);
        verify(exampleRepository, never()).delete(any());
    }

    @Test
    void unapprovedExamplesCanBeDeleted() {
        Example example = savedExternalExample();

        service.deleteExample(review.getId(), example.getId(), "editor");

        verify(exampleRepository).delete(example);
    }

    @Test
    void rejectsTransfersOutsideTheReview() {
        Example example = savedExternalExample();
        var foreignSense = new UpdateExampleRequest(UUID.randomUUID(), false);
        UUID reviewId = review.getId();
        UUID exampleId = example.getId();

        assertThatThrownBy(() -> service.updateExample(reviewId, exampleId, foreignSense, "editor"))
                .isInstanceOf(NotFoundException.class);
        assertThat(example.getSense()).isNull();
    }

    // Helpers

    // An example from another source, already saved in the perēklis
    private Example savedExternalExample() {
        var example = ExampleService.createExample(review.getId(), createExternalExampleRequest("https://example.com"));
        when(exampleRepository.findByIdAndReviewId(example.getId(), review.getId())).thenReturn(Optional.of(example));
        return example;
    }

    // The first page of saved examples, as the dialog loads it
    private List<ExampleResponse> getFirstExamplePage() {
        return service.getExamplesPage(review.getId(), null, null, "", false, 0, 25).items();
    }

    // Pretends the perēklis has exactly this one saved example
    private void givenSavedExample(Example example) {
        var count = mock(ExampleRepository.ApprovalCount.class);
        when(count.getTotal()).thenReturn(1L);
        when(exampleRepository.countSavedExamplesByApproval(review.getId(), null, null, "", null, false))
                .thenReturn(count);
        when(exampleRepository.findSavedExamplePage(eq(review.getId()), isNull(), isNull(),
                eq(""), isNull(), eq(false), eq(false), any())).thenReturn(List.of(example));
    }

    // A request to save an example from another source with this URL
    private static SaveExampleRequest createExternalExampleRequest(String url) {
        return new SaveExampleRequest(ExampleSource.EXTERNAL, null, null, "vārds", "Citāts", url, null, null, null);
    }
}
