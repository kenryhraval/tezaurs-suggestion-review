package lv.tezaurs.tip.example.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lv.tezaurs.tip.user.service.CurrentUserService;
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
import lv.tezaurs.tip.review.entity.ReviewStatus;
import lv.tezaurs.tip.review.entity.ReviewType;
import lv.tezaurs.tip.review.repository.ReviewRepository;
import lv.tezaurs.tip.review.service.ReviewAccessService;
import lv.tezaurs.tip.sense.entity.Sense;
import lv.tezaurs.tip.sense.repository.SenseRepository;
import lv.tezaurs.tip.sense.service.SenseLookupService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ExampleServiceTest {
    private final ReviewRepository reviews = mock(ReviewRepository.class);
    private final ExampleRepository exampleRepository = mock(ExampleRepository.class);
    private final SenseRepository senseRepository = mock(SenseRepository.class);
    private final CurrentUserService currentUserService = spy(new CurrentUserService());
    private final ExampleService service = new ExampleService(exampleRepository, new SenseLookupService(senseRepository),
            new ReviewAccessService(reviews, currentUserService), currentUserService);
    private Review review;

    @BeforeEach
    void prepareReview() {
        when(currentUserService.usernameFrom("user")).thenReturn(Optional.of("user"));
        when(currentUserService.usernameFrom("editor")).thenReturn(Optional.of("editor"));
        review = new Review("vārds", ReviewStatus.IN_PROGRESS, "review01");
        review.setType(ReviewType.ENTRY);
        review.setMatchedEntryId(null);
        when(reviews.findById(review.getId())).thenReturn(Optional.of(review));
        when(reviews.findLockedById(review.getId())).thenReturn(Optional.of(review));
        when(exampleRepository.save(any())).thenAnswer(call -> call.getArgument(0));
    }

    @Test
    void deletesUnapprovedExamplesFromTheChosenCorpus() {
        service.deleteUnapprovedExamplesBySource(review.getId(), Corpus.LVK2022, "editor");

        verify(exampleRepository).deleteUnapprovedBySource(review.getId(), ExampleSource.CORPUS, Corpus.LVK2022);
    }

    @Test
    void rejectsBulkRemovalFromClosedReviews() {
        review.setStatus(ReviewStatus.NEEDS_EXPERT);
        assertThatThrownBy(() -> service.deleteUnapprovedExamplesBySource(review.getId(), Corpus.LVK2022, "editor"))
                .isInstanceOf(ConflictException.class);
        verify(exampleRepository, never()).deleteUnapprovedBySource(any(), any(), any());
    }

    @Test
    void batchSavingReusesExistingOccurrencesAndKeepsSourceMetadata() {
        var request = new SaveExampleRequest(ExampleSource.CORPUS, Corpus.LVK2022, 123L,
                "vārds", "Piemērs", "https://korpuss.lv/search", "Avots", null, null, null);
        Example existing = ExampleService.createExample(review.getId(), request, "editor");
        when(exampleRepository.findByReviewIdAndCorpusAndTokenNumber(review.getId(), Corpus.LVK2022, 123L))
                .thenReturn(Optional.of(existing));
        when(exampleRepository.countByReviewId(review.getId())).thenReturn(4_999L);
        var responses = service.saveExamples(review.getId(), List.of(request, createExternalExampleRequest("https://example.com")),
                "user");

        assertThat(responses).hasSize(2);
        assertThat(responses.getFirst().id()).isEqualTo(existing.getId());
        assertThat(responses.getFirst().reference()).isEqualTo("Avots");
        assertThat(responses.getLast().createdBy()).isEqualTo("user");
        verify(exampleRepository, times(1)).save(any());
    }

    @Test
    void batchSavingChecksTheReviewLimitAcrossNewExamples() {
        when(exampleRepository.countByReviewId(review.getId())).thenReturn(4_999L);

        var first = createExternalExampleRequest("https://example.com/first");
        var second = createExternalExampleRequest("https://example.com/second");
        assertThatThrownBy(() -> service.saveExamples(review.getId(), List.of(first, second), "user"))
                .isInstanceOf(ConflictException.class).hasMessageContaining("līdz 5000");

        verify(exampleRepository).save(any());
    }

    @Test
    void rejectsSavingExamplesWhenAnotherEditorLockedTheReview() {
        review.setAssignee("reviewer");
        review.setEditingLocked(true);
        var request = new SaveExampleRequest(ExampleSource.CORPUS, Corpus.LVK2022, 123L,
                "vārds", "Piemērs", null, null, null, null, null);

        assertThatThrownBy(() -> service.saveExamples(review.getId(), List.of(request), "user"))
                .isInstanceOf(ConflictException.class);
        verify(exampleRepository, never()).save(any());
    }

    @Test
    void displaysSavedCorpusCitationsWithoutMarkupAndPreservesTheStoredText() {
        var request = new SaveExampleRequest(ExampleSource.CORPUS, Corpus.LVK2022, 123L,
                "vārds", "<p>Pirmais.</p><p>Otrais &amp; trešais.</p>",
                "https://korpuss.lv", null, null, null, null);
        Example saved = ExampleService.createExample(review.getId(), request, "reviewer");
        givenSavedExample(saved);

        assertThat(getFirstExamplePage()).singleElement().satisfies(response ->
                assertThat(response.citation()).isEqualTo("Pirmais. Otrais & trešais."));
        assertThat(saved.getCitation()).isEqualTo(request.citation());
        assertThat(CorpusTextFormatter.format("2 < 5; &lt;vārds&gt;")).isEqualTo("2 < 5; <vārds>");
    }

    @Test
    void preservesTheExactCorpusMatchWhenReloadingSavedExamples() {
        var request = new SaveExampleRequest(ExampleSource.CORPUS, Corpus.LVK2022, 123L,
                "lemt", "Viņi lemj šodien.", "https://korpuss.lv", null, null, 5, 9);
        Example saved = ExampleService.createExample(review.getId(), request, "reviewer");
        givenSavedExample(saved);

        assertThat(getFirstExamplePage()).singleElement().satisfies(response -> {
            assertThat(response.citation().substring(response.matchStart(), response.matchEnd())).isEqualTo("lemj");
        });
    }

    @Test
    void rejectsSavingExamplesWithoutAnEditorUsername() {
        var request = createExternalExampleRequest("https://example.com");

        assertThatThrownBy(() -> service.saveExamples(review.getId(), List.of(request), "invalid"))
                .isInstanceOf(ConflictException.class).hasMessage("Lai veiktu šo darbību, jāpiesakās.");
        verify(exampleRepository, never()).save(any());
    }

    @Test
    void rejectsHighlightBoundariesOutsideTheSavedCitation() {
        var request = new SaveExampleRequest(ExampleSource.CORPUS, Corpus.LVK2022, 123L,
                "lemt", "Viņi lemj.", "https://korpuss.lv", null, null, 5, 100);

        assertThatThrownBy(() -> service.saveExamples(review.getId(), List.of(request), "user"))
                .isInstanceOf(ConflictException.class).hasMessage("Piemēra izcēluma robežas nav derīgas.");
        verify(exampleRepository, never()).save(any());
    }

    @Test
    void cannotDeleteAnExampleOutsideTheReview() {
        assertThatThrownBy(() -> service.deleteExample(review.getId(), UUID.randomUUID(), "editor"))
                .isInstanceOf(NotFoundException.class);

        verify(exampleRepository, never()).delete(any());
    }

    @Test
    void rejectsUnsafeSourceUrlsAndInconsistentCorpusMetadata() {
        for (String url : new String[]{"javascript:alert(1)", "https://", "bad url", "file:///tmp/example"}) {
            assertThatThrownBy(() -> service.saveExamples(review.getId(), List.of(createExternalExampleRequest(url)), "user"))
                    .isInstanceOf(ConflictException.class);
        }
        var savedExamples = service.saveExamples(review.getId(),
                List.of(createExternalExampleRequest("https://example.com")), "user");
        assertThat(savedExamples.getFirst().source()).isEqualTo(ExampleSource.EXTERNAL);
        assertThatThrownBy(() -> service.saveExamples(review.getId(), List.of(new SaveExampleRequest(
                ExampleSource.CORPUS, null, null, "vārds", "citāts", "https://example.com", null, null, null, null)), "user"))
                .isInstanceOf(ConflictException.class);
        assertThatThrownBy(() -> service.saveExamples(review.getId(), List.of(new SaveExampleRequest(
                ExampleSource.EXTERNAL, Corpus.LVK2022, null, "vārds", "citāts", "https://example.com", null, null, null, null)), "user"))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    void distinguishesCorpusOccurrencesByTokenNumber() {
        var existingRequest = new SaveExampleRequest(ExampleSource.CORPUS, Corpus.LVK2022, 123L,
                "vārds", "Tas pats teikums.", "https://example.com", null, null, null, null);
        var otherRequest = new SaveExampleRequest(ExampleSource.CORPUS, Corpus.LVK2022, 456L,
                "vārds", "Tas pats teikums.", "https://example.com", null, null, null, null);
        var existing = ExampleService.createExample(review.getId(), existingRequest, "editor");
        when(exampleRepository.findByReviewIdAndCorpusAndTokenNumber(review.getId(), Corpus.LVK2022, 123L))
                .thenReturn(Optional.of(existing));

        assertThat(service.saveExamples(review.getId(), List.of(existingRequest), "user").getFirst().id()).isEqualTo(existing.getId());
        assertThat(service.saveExamples(review.getId(), List.of(otherRequest), "user").getFirst().id()).isNotEqualTo(existing.getId());
        verify(exampleRepository).save(any());
    }

    @Test
    void canApproveAnExampleForAnExistingSense() {
        Example example = savedExternalExample();
        Sense dictionarySense = new Sense(UUID.randomUUID(), review.getId(), "Esoša nozīme", 7, 1);
        when(senseRepository.findByIdAndReviewId(dictionarySense.getId(), review.getId()))
                .thenReturn(Optional.of(dictionarySense));

        service.updateExample(review.getId(), example.getId(), new UpdateExampleRequest(dictionarySense.getId(), true), "editor");

        assertThat(example.getSense()).isSameAs(dictionarySense);
        assertThat(example.isApproved()).isTrue();
    }

    @Test
    void exampleApprovalIsIndependentOfSenseApprovalAndProtectsItFromRemoval() {
        Example example = savedExternalExample();
        Sense sense = new Sense(review.getId());
        when(senseRepository.findByIdAndReviewId(sense.getId(), review.getId())).thenReturn(Optional.of(sense));

        assertThatThrownBy(() -> service.updateExample(review.getId(), example.getId(), new UpdateExampleRequest(null, true), "editor"))
                .isInstanceOf(ConflictException.class);
        service.updateExample(review.getId(), example.getId(), new UpdateExampleRequest(sense.getId(), true), "editor");
        assertThat(example.isApproved()).isTrue();
        assertThat(sense.isApproved()).isFalse();
        assertThatThrownBy(() -> service.deleteExample(review.getId(), example.getId(), "editor")).isInstanceOf(ConflictException.class);
        service.updateExample(review.getId(), example.getId(), new UpdateExampleRequest(sense.getId(), false), "editor");
        service.deleteExample(review.getId(), example.getId(), "editor");
        verify(exampleRepository).delete(example);
    }

    @Test
    void rejectsTransfersOutsideTheReview() {
        Example example = savedExternalExample();
        var foreignSense = new UpdateExampleRequest(UUID.randomUUID(), false);

        assertThatThrownBy(() -> service.updateExample(review.getId(), example.getId(), foreignSense, "editor"))
                .isInstanceOf(NotFoundException.class);
        assertThat(example.getSense()).isNull();
    }

    private Example savedExternalExample() {
        var example = ExampleService.createExample(review.getId(), createExternalExampleRequest("https://example.com"), "editor");
        when(exampleRepository.findByIdAndReviewId(example.getId(), review.getId())).thenReturn(Optional.of(example));
        return example;
    }

    private List<ExampleResponse> getFirstExamplePage() {
        return service.getExamplesPage(review.getId(), null, null, "", false, false, 0, 25).items();
    }

    private void givenSavedExample(Example example) {
        var count = mock(ExampleRepository.ApprovalCount.class);
        when(count.getTotal()).thenReturn(1L);
        when(exampleRepository.countSavedExamplesByApproval(review.getId(), null, null, "", null, false))
                .thenReturn(List.of(count));
        when(exampleRepository.findSavedExamplePage(eq(review.getId()), isNull(), isNull(),
                eq(""), isNull(), eq(false), eq(false), any())).thenReturn(List.of(example));
    }

    private static SaveExampleRequest createExternalExampleRequest(String url) {
        return new SaveExampleRequest(ExampleSource.EXTERNAL, null, null, "vārds", "Citāts", url, null, null, null, null);
    }
}
