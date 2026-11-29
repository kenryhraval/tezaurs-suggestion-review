package lv.tezaurs.tip.example.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lv.tezaurs.tip.auth.service.CurrentUserService;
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
import lv.tezaurs.tip.sense.entity.Sense;
import lv.tezaurs.tip.sense.repository.SenseRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ExampleServiceTest {
    private final ReviewRepository reviews = mock(ReviewRepository.class);
    private final ExampleRepository exampleRepository = mock(ExampleRepository.class);
    private final SenseRepository senseRepository = mock(SenseRepository.class);
    private final CurrentUserService users = mock(CurrentUserService.class);
    private final ExampleService service = new ExampleService(reviews, exampleRepository, users, senseRepository);
    private Review review;

    @BeforeEach
    void prepareReview() {
        when(users.usernameFrom("authorization")).thenReturn(Optional.of("user"));
        review = new Review("vārds", "reviewer", "case01");
        review.setStatus(ReviewStatus.IN_PROGRESS);
        review.setLastStatusChangedBy("reviewer");
        review.setType(ReviewType.ENTRY);
        review.setMatchedEntryId(null);
        when(reviews.findById(review.getId())).thenReturn(Optional.of(review));
        when(reviews.findLockedById(review.getId())).thenReturn(Optional.of(review));
        when(exampleRepository.save(any())).thenAnswer(call -> call.getArgument(0));
    }

    @Test
    void removesOnlyUnapprovedExamplesFromTheChosenCorpus() {
        var removable = new Example(review.getId(), new SaveExampleRequest(ExampleSource.CORPUS,
                Corpus.LVK2022, 1L, "vārds", "Piemērs", "https://korpuss.lv", null, null, null, null), "editor");
        var approved = new Example(review.getId(), new SaveExampleRequest(ExampleSource.CORPUS,
                Corpus.LVK2022, 2L, "vārds", "Apstiprināts piemērs", "https://korpuss.lv", null, null, null, null), "editor");
        approved.reassignTo(new Sense(review.getId(), null));
        approved.setApproved(true);
        when(exampleRepository.findFilteredForReviewAndCurrentEntry(review.getId(), null, ExampleSource.CORPUS, Corpus.LVK2022, "", null, false))
                .thenReturn(List.of(removable, approved));

        service.deleteUnapprovedExamplesBySource(review.getId(), Corpus.LVK2022);
        verify(exampleRepository).deleteAll(List.of(removable));
    }

    @Test
    void rejectsBulkRemovalFromClosedReviews() {
        review.setStatus(ReviewStatus.NEEDS_EXPERT);
        review.setLastStatusChangedBy("editor");
        assertThatThrownBy(() -> service.deleteUnapprovedExamplesBySource(review.getId(), Corpus.LVK2022))
                .isInstanceOf(ConflictException.class);
        verify(exampleRepository, never()).deleteAll(any());
    }

    @Test
    void batchSavingReusesExistingOccurrencesAndKeepsSourceMetadata() {
        var request = new SaveExampleRequest(ExampleSource.CORPUS, Corpus.LVK2022, 123L,
                "vārds", "Piemērs", "https://korpuss.lv/search", "Avots", null, null, null);
        Example existing = new Example(review.getId(), request, "editor");
        when(exampleRepository.findByReviewIdAndCorpusAndTokenNumber(review.getId(), Corpus.LVK2022, 123L))
                .thenReturn(Optional.of(existing));
        when(exampleRepository.countByReviewId(review.getId())).thenReturn(4_999L);
        var responses = service.saveExamples(review.getId(), List.of(request, createExternalExampleRequest("https://example.com")),
                "authorization");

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
        assertThatThrownBy(() -> service.saveExamples(review.getId(), List.of(first, second), "authorization"))
                .isInstanceOf(ConflictException.class).hasMessageContaining("līdz 5000");

        verify(exampleRepository).save(any());
    }

    @Test
    void displaysSavedCorpusCitationsWithoutMarkupAndPreservesTheStoredText() {
        var request = new SaveExampleRequest(ExampleSource.CORPUS, Corpus.LVK2022, 123L,
                "vārds", "<p>Pirmais.</p><p>Otrais &amp; trešais.</p>",
                "https://korpuss.lv", null, null, null, null);
        Example saved = new Example(review.getId(), request, "reviewer");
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
        Example saved = new Example(review.getId(), request, "reviewer");
        givenSavedExample(saved);

        assertThat(getFirstExamplePage()).singleElement().satisfies(response -> {
            assertThat(response.citation().substring(response.matchStart(), response.matchEnd())).isEqualTo("lemj");
        });
    }

    @Test
    void rejectsHighlightBoundariesOutsideTheSavedCitation() {
        var request = new SaveExampleRequest(ExampleSource.CORPUS, Corpus.LVK2022, 123L,
                "lemt", "Viņi lemj.", "https://korpuss.lv", null, null, 5, 100);

        assertThatThrownBy(() -> service.saveExample(review.getId(), request, null))
                .isInstanceOf(ConflictException.class).hasMessage("Piemēra izcēluma robežas nav derīgas.");
        verify(exampleRepository, never()).save(any());
    }

    @Test
    void cannotDeleteAnExampleOutsideTheReview() {
        assertThatThrownBy(() -> service.deleteExample(review.getId(), UUID.randomUUID()))
                .isInstanceOf(NotFoundException.class);

        verify(exampleRepository, never()).delete(any());
    }

    @Test
    void rejectsUnsafeSourceUrlsAndInconsistentCorpusMetadata() {
        for (String url : new String[]{"javascript:alert(1)", "https://", "bad url", "file:///tmp/example"}) {
            assertThatThrownBy(() -> service.saveExample(review.getId(), createExternalExampleRequest(url), null)).isInstanceOf(ConflictException.class);
        }
        assertThat(service.saveExample(review.getId(), createExternalExampleRequest("https://example.com"), null).source()).isEqualTo(ExampleSource.EXTERNAL);
        assertThatThrownBy(() -> service.saveExample(review.getId(), new SaveExampleRequest(
                ExampleSource.CORPUS, null, null, "vārds", "citāts", "https://example.com", null, null, null, null), null))
                .isInstanceOf(ConflictException.class);
        assertThatThrownBy(() -> service.saveExample(review.getId(), new SaveExampleRequest(
                ExampleSource.EXTERNAL, Corpus.LVK2022, null, "vārds", "citāts", "https://example.com", null, null, null, null), null))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    void distinguishesCorpusOccurrencesByTokenNumber() {
        var existingRequest = new SaveExampleRequest(ExampleSource.CORPUS, Corpus.LVK2022, 123L,
                "vārds", "Tas pats teikums.", "https://example.com", null, null, null, null);
        var otherRequest = new SaveExampleRequest(ExampleSource.CORPUS, Corpus.LVK2022, 456L,
                "vārds", "Tas pats teikums.", "https://example.com", null, null, null, null);
        var existing = new Example(review.getId(), existingRequest, "editor");
        when(exampleRepository.findByReviewIdAndCorpusAndTokenNumber(review.getId(), Corpus.LVK2022, 123L))
                .thenReturn(Optional.of(existing));

        assertThat(service.saveExample(review.getId(), existingRequest, null).id()).isEqualTo(existing.getId());
        assertThat(service.saveExample(review.getId(), otherRequest, null).id()).isNotEqualTo(existing.getId());
        verify(exampleRepository).save(any());
    }

    @Test
    void canApproveAnExampleForAnExistingSense() {
        Example example = savedExternalExample();
        Sense dictionarySense = new Sense(UUID.randomUUID(), review.getId(), null, "Esoša nozīme", 7, 1);
        when(senseRepository.findByIdAndReviewId(dictionarySense.getId(), review.getId()))
                .thenReturn(Optional.of(dictionarySense));

        service.updateExample(review.getId(), example.getId(), new UpdateExampleRequest(dictionarySense.getId(), true));

        assertThat(example.getSense()).isSameAs(dictionarySense);
        assertThat(example.isApproved()).isTrue();
    }

    @Test
    void exampleApprovalIsIndependentOfSenseApprovalAndProtectsItFromRemoval() {
        Example example = savedExternalExample();
        Sense sense = new Sense(review.getId(), null);
        when(senseRepository.findByIdAndReviewId(sense.getId(), review.getId())).thenReturn(Optional.of(sense));

        assertThatThrownBy(() -> service.updateExample(review.getId(), example.getId(), new UpdateExampleRequest(null, true)))
                .isInstanceOf(ConflictException.class);
        service.updateExample(review.getId(), example.getId(), new UpdateExampleRequest(sense.getId(), true));
        assertThat(example.isApproved()).isTrue();
        assertThat(sense.isApproved()).isFalse();
        assertThatThrownBy(() -> service.deleteExample(review.getId(), example.getId())).isInstanceOf(ConflictException.class);
        service.updateExample(review.getId(), example.getId(), new UpdateExampleRequest(sense.getId(), false));
        service.deleteExample(review.getId(), example.getId());
        verify(exampleRepository).delete(example);
    }

    @Test
    void rejectsTransfersOutsideTheCurrentReviewAndEntryChoice() {
        Example example = savedExternalExample();
        Sense senseFromAnotherEntry = new Sense(review.getId(), 200);
        when(senseRepository.findByIdAndReviewId(senseFromAnotherEntry.getId(), review.getId()))
                .thenReturn(Optional.of(senseFromAnotherEntry));

        var foreignSense = new UpdateExampleRequest(UUID.randomUUID(), false);
        assertThatThrownBy(() -> service.updateExample(review.getId(), example.getId(), foreignSense))
                .isInstanceOf(NotFoundException.class);

        var wrongEntry = new UpdateExampleRequest(senseFromAnotherEntry.getId(), false);
        assertThatThrownBy(() -> service.updateExample(review.getId(), example.getId(), wrongEntry))
                .isInstanceOf(ConflictException.class);

        example.reassignTo(senseFromAnotherEntry);
        var detach = new UpdateExampleRequest(null, false);
        assertThatThrownBy(() -> service.updateExample(review.getId(), example.getId(), detach))
                .isInstanceOf(ConflictException.class);
        assertThat(example.getSense()).isSameAs(senseFromAnotherEntry);
    }

    private Example savedExternalExample() {
        var example = new Example(review.getId(), createExternalExampleRequest("https://example.com"), "editor");
        when(exampleRepository.findByIdAndReviewId(example.getId(), review.getId())).thenReturn(Optional.of(example));
        return example;
    }

    private List<ExampleResponse> getFirstExamplePage() {
        return service.getExamplesPage(review.getId(), null, null, "", false, false, 0, 25).items();
    }

    private void givenSavedExample(Example example) {
        var count = mock(ExampleRepository.ApprovalCount.class);
        when(count.getTotal()).thenReturn(1L);
        when(exampleRepository.countSavedExamplesByApprovalForCurrentEntry(review.getId(), null, null, null, "", null, false))
                .thenReturn(List.of(count));
        when(exampleRepository.findSavedExamplePageForCurrentEntry(eq(review.getId()), isNull(), isNull(), isNull(),
                eq(""), isNull(), eq(false), eq(false), any())).thenReturn(List.of(example));
    }

    private static SaveExampleRequest createExternalExampleRequest(String url) {
        return new SaveExampleRequest(ExampleSource.EXTERNAL, null, null, "vārds", "Citāts", url, null, null, null, null);
    }
}
