package lv.tezaurs.tip.corpus.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.LongStream;
import lv.tezaurs.tip.common.web.ProxyUsernameResolver;
import lv.tezaurs.tip.review.entity.Review;
import lv.tezaurs.tip.review.entity.ReviewStatus;
import lv.tezaurs.tip.review.entity.ReviewType;
import lv.tezaurs.tip.review.repository.ReviewRepository;
import lv.tezaurs.tip.common.error.ConflictException;
import lv.tezaurs.tip.common.error.CorpusUnavailableException;
import lv.tezaurs.tip.common.error.NotFoundException;
import lv.tezaurs.tip.corpus.dto.Corpus;
import lv.tezaurs.tip.corpus.dto.CorpusMatchCount;
import lv.tezaurs.tip.corpus.dto.CorpusSearchResponse;
import lv.tezaurs.tip.example.dto.SaveExampleRequest;
import lv.tezaurs.tip.corpus.dto.SelectCorpusExamplesRequest;
import lv.tezaurs.tip.example.service.ExampleService;
import lv.tezaurs.tip.review.service.ReviewAccessService;
import org.junit.jupiter.api.*;
import org.mockito.ArgumentCaptor;

class CorpusServiceTest {
    private static final String EDITOR_AUTHORIZATION = "Basic ZWRpdG9yOnRlc3Q=";

    private final ReviewRepository reviews = mock(ReviewRepository.class);
    private final ExampleService examples = mock(ExampleService.class);
    private CorpusService service;
    private Review review;

    @BeforeEach
    void setUpCorpusSelection() {
        service = spy(new CorpusService(new ReviewAccessService(reviews, new ProxyUsernameResolver()), examples));
        review = new Review("vārds", ReviewStatus.IN_PROGRESS, "review01");
        review.setType(ReviewType.ENTRY);
        review.setMatchedEntryId(null);
        givenSavedCorpusTokens();
        when(reviews.findLockedById(review.getId())).thenReturn(Optional.of(review));
        when(examples.countRemainingExampleSlots(review.getId())).thenReturn(200L);
        for (int page = 1; page <= 3; page++) {
            doReturn(createCorpusPage(page)).when(service).fetchBulkResultsPage(createCorpusSelectionRequest(null), page);
        }
        doAnswer(call -> {
            int sampleSize = call.getArgument(1);
            int pageNumber = call.getArgument(2);
            int total = Math.min(sampleSize, 5);
            List<CorpusSearchResponse.CorpusExample> sampledExamples = LongStream.rangeClosed(1, total)
                    .mapToObj(this::createCorpusExample).toList();
            return new CorpusSearchResponse(Corpus.LVK2022, "LVK2022", "vārds", pageNumber, sampleSize,
                    total, sampledExamples);
        }).when(service).fetchRandomSamplePage(any(), anyInt(), anyInt());
    }

    private CorpusSearchResponse.CorpusExample createCorpusExample(long token) {
        return new CorpusSearchResponse.CorpusExample(token, "", "vārds", "", "Piemērs " + token,
                "Avots", "Avots", null, null, null);
    }

    private CorpusSearchResponse createCorpusPage(int page) {
        long firstToken = (page - 1) * 2L + 1;
        var examples = LongStream.rangeClosed(firstToken, Math.min(firstToken + 1, 5))
                .mapToObj(this::createCorpusExample).toList();
        return new CorpusSearchResponse(Corpus.LVK2022, "LVK2022", "vārds", page, 2, 5,
                examples);
    }

    private void givenSavedCorpusTokens(Long... tokenNumbers) {
        when(examples.findSelectedTokenNumbersByReviewAndCorpus(review.getId(), Corpus.LVK2022))
                .thenAnswer(call -> new HashSet<>(List.of(tokenNumbers)));
    }

    private SelectCorpusExamplesRequest createCorpusSelectionRequest(Integer count) {
        return new SelectCorpusExamplesRequest(Corpus.LVK2022, "vārds", true, count);
    }

    @SuppressWarnings("unchecked")
    private List<SaveExampleRequest> captureSavedCorpusSelection() {
        ArgumentCaptor<List<SaveExampleRequest>> selected = ArgumentCaptor.forClass(List.class);
        verify(examples).saveExamples(eq(review.getId()), selected.capture(), eq(EDITOR_AUTHORIZATION));
        return selected.getValue();
    }

    @Test
    void returnsCountsForAllCorporaAndKeepsFailuresDistinctFromZeroMatches() {
        doAnswer(call -> {
            Corpus corpus = call.getArgument(1);
            if (corpus == Corpus.LVK2022) {
                throw new CorpusUnavailableException(new RuntimeException());
            }
            return corpus == Corpus.LVK2018 ? 0L : 12L;
        }).when(service).countMatches(eq("vārds"), any(), eq(true));

        List<CorpusMatchCount> counts = service.countMatchesInAllCorpora("vārds", true);

        assertThat(counts).hasSize(Corpus.values().length);
        assertThat(counts).filteredOn(count -> count.id() == Corpus.LVK2022).singleElement()
                .satisfies(count -> {
                    assertThat(count.total()).isNull();
                    assertThat(count.error()).isNotBlank();
                });
        assertThat(counts).filteredOn(count -> count.id() == Corpus.LVK2018).singleElement()
                .satisfies(count -> {
                    assertThat(count.total()).isZero();
                    assertThat(count.error()).isNull();
                });
        assertThat(counts).filteredOn(count -> count.id() == Corpus.TIMEKLIS).singleElement()
                .extracting(CorpusMatchCount::total).isEqualTo(12L);
        for (Corpus corpus : Corpus.values()) {
            verify(service).countMatches("vārds", corpus, true);
        }
    }

    @Test
    void rejectsRandomSelectionBeyondRemainingCapacityBeforeCallingTheCorpus() {
        when(examples.countRemainingExampleSlots(review.getId())).thenReturn(2L);

        assertThatThrownBy(() -> service.selectAndSaveCorpusExamples(review.getId(), createCorpusSelectionRequest(3), EDITOR_AUTHORIZATION))
                .isInstanceOf(ConflictException.class).hasMessageContaining("vēl 2");

        verify(service, never()).fetchRandomSamplePage(any(), anyInt(), anyInt());
        verify(examples, never()).saveExamples(any(), any(), any());
    }

    @Test
    void rejectsOversizedSelectionsBeforeFetchingFurtherPages() {
        when(examples.countRemainingExampleSlots(review.getId())).thenReturn(2L);

        assertThatThrownBy(() -> service.selectAndSaveCorpusExamples(review.getId(), createCorpusSelectionRequest(null), EDITOR_AUTHORIZATION))
                .isInstanceOf(ConflictException.class).hasMessageContaining("vēl 2");

        verify(service, never()).fetchBulkResultsPage(any(), eq(2));
        verify(examples, never()).saveExamples(any(), any(), any());
    }

    @Test
    void rejectsOversizedSelectionBeforeSavingWhenSavedExamplesDoNotMatchTheQuery() {
        when(examples.countRemainingExampleSlots(review.getId())).thenReturn(4L);
        givenSavedCorpusTokens(100L);

        assertThatThrownBy(() -> service.selectAndSaveCorpusExamples(review.getId(), createCorpusSelectionRequest(null), EDITOR_AUTHORIZATION))
                .isInstanceOf(ConflictException.class).hasMessageContaining("vēl 4");

        verify(examples, never()).saveExamples(any(), any(), any());
    }

    @Test
    void selectingAlreadySavedExamplesDoesNotRequireAdditionalSlots() {
        when(examples.countRemainingExampleSlots(review.getId())).thenReturn(0L);
        givenSavedCorpusTokens(1L, 2L, 3L, 4L, 5L);

        service.selectAndSaveCorpusExamples(review.getId(), createCorpusSelectionRequest(null), EDITOR_AUTHORIZATION);

        assertThat(captureSavedCorpusSelection()).isEmpty();
    }

    @Test
    void allowsSelectingAllWhenSavedOccurrencesLeaveEnoughCapacity() {
        when(examples.countRemainingExampleSlots(review.getId())).thenReturn(4L);
        givenSavedCorpusTokens(1L);

        service.selectAndSaveCorpusExamples(review.getId(), createCorpusSelectionRequest(null), EDITOR_AUTHORIZATION);

        assertThat(captureSavedCorpusSelection()).hasSize(4);
    }

    @Test
    void searchesWithoutLoadingOrCheckingAnyReview() {
        assertThat(service.fetchBulkResultsPage(createCorpusSelectionRequest(null), 2).page()).isEqualTo(2);
        verifyNoInteractions(reviews);
    }

    @Test
    void fetchesAllPagesBeforeSavingAndSkipsSavedOccurrences() {
        givenSavedCorpusTokens(1L);
        service.selectAndSaveCorpusExamples(review.getId(), createCorpusSelectionRequest(null), EDITOR_AUTHORIZATION);
        assertThat(captureSavedCorpusSelection()).extracting(SaveExampleRequest::tokenNumber).containsExactly(2L, 3L, 4L, 5L);
        var order = inOrder(service, examples);
        order.verify(service).fetchBulkResultsPage(createCorpusSelectionRequest(null), 3);
        order.verify(examples).saveExamples(eq(review.getId()), anyList(), eq(EDITOR_AUTHORIZATION));
    }

    @Test
    void randomSelectionAllowsForSavedExamplesAndFetchesOneServerSample() {
        givenSavedCorpusTokens(1L, 2L, 3L);
        service.selectAndSaveCorpusExamples(review.getId(), createCorpusSelectionRequest(2), EDITOR_AUTHORIZATION);
        assertThat(captureSavedCorpusSelection()).extracting(SaveExampleRequest::tokenNumber).containsExactlyInAnyOrder(4L, 5L);
        verify(service).fetchRandomSamplePage(createCorpusSelectionRequest(2), 5, 1);
        verify(service, never()).searchExamples(anyString(), any(), anyInt(), anyBoolean(), anyString());
    }

    @Test
    void selectingFiftyExamplesUsesOneSampleRequestInsteadOfFetchingRandomPages() {
        List<CorpusSearchResponse.CorpusExample> sampledExamples = LongStream.rangeClosed(1, 50)
                .mapToObj(this::createCorpusExample).toList();
        doReturn(new CorpusSearchResponse(Corpus.LVK2022, "LVK2022", "vārds", 1, 50, 50,
                sampledExamples))
                .when(service).fetchRandomSamplePage(createCorpusSelectionRequest(50), 50, 1);

        service.selectAndSaveCorpusExamples(review.getId(), createCorpusSelectionRequest(50), EDITOR_AUTHORIZATION);

        assertThat(captureSavedCorpusSelection()).hasSize(50).extracting(SaveExampleRequest::tokenNumber).doesNotHaveDuplicates();
        verify(service, times(1)).fetchRandomSamplePage(any(), anyInt(), anyInt());
        verify(service, never()).searchExamples(anyString(), any(), anyInt(), anyBoolean(), anyString());
    }

    @Test
    void limitsTheSelectionWhenSavedExamplesDoNotMatchTheCurrentQuery() {
        givenSavedCorpusTokens(100L);

        service.selectAndSaveCorpusExamples(review.getId(), createCorpusSelectionRequest(2), EDITOR_AUTHORIZATION);

        assertThat(captureSavedCorpusSelection()).hasSize(2).extracting(SaveExampleRequest::tokenNumber)
                .doesNotContain(100L).doesNotHaveDuplicates();
        verify(service).fetchRandomSamplePage(createCorpusSelectionRequest(2), 3, 1);
    }

    @Test
    void fetchesEverySampleBatchBeforeSavingAndSkipsDuplicateOccurrences() {
        givenSavedCorpusTokens(1L);
        doReturn(new CorpusSearchResponse(Corpus.LVK2022, "LVK2022", "vārds", 1, 2, 4,
                List.of(createCorpusExample(1), createCorpusExample(4))))
                .when(service).fetchRandomSamplePage(createCorpusSelectionRequest(3), 4, 1);
        doReturn(new CorpusSearchResponse(Corpus.LVK2022, "LVK2022", "vārds", 2, 2, 4,
                List.of(createCorpusExample(5), createCorpusExample(6))))
                .when(service).fetchRandomSamplePage(createCorpusSelectionRequest(3), 4, 2);

        service.selectAndSaveCorpusExamples(review.getId(), createCorpusSelectionRequest(3), EDITOR_AUTHORIZATION);

        assertThat(captureSavedCorpusSelection()).extracting(SaveExampleRequest::tokenNumber).containsExactlyInAnyOrder(4L, 5L, 6L);
        var operations = inOrder(service, examples);
        operations.verify(service).fetchRandomSamplePage(createCorpusSelectionRequest(3), 4, 2);
        operations.verify(examples).saveExamples(eq(review.getId()), anyList(), eq(EDITOR_AUTHORIZATION));
    }

    @Test
    void doesNotSavePartialSelectionsWhenASampleBatchFails() {
        doReturn(new CorpusSearchResponse(Corpus.LVK2022, "LVK2022", "vārds", 1, 2, 3,
                List.of(createCorpusExample(1), createCorpusExample(2))))
                .when(service).fetchRandomSamplePage(createCorpusSelectionRequest(3), 3, 1);
        doThrow(new CorpusUnavailableException(new RuntimeException()))
                .when(service).fetchRandomSamplePage(createCorpusSelectionRequest(3), 3, 2);

        assertThatThrownBy(() -> service.selectAndSaveCorpusExamples(review.getId(), createCorpusSelectionRequest(3), EDITOR_AUTHORIZATION))
                .isInstanceOf(CorpusUnavailableException.class);
        verify(examples, never()).saveExamples(any(), any(), any());
    }

    @Test
    void returnsAllRemainingOccurrencesIfFewerThanRequestedAreAvailable() {
        givenSavedCorpusTokens(1L, 2L, 3L, 4L);
        service.selectAndSaveCorpusExamples(review.getId(), createCorpusSelectionRequest(50), EDITOR_AUTHORIZATION);
        assertThat(captureSavedCorpusSelection()).extracting(SaveExampleRequest::tokenNumber).containsExactly(5L);
    }

    @Test
    void doesNotSavePartialSelectionsWhenACorpusPageFails() {
        doThrow(new CorpusUnavailableException(new RuntimeException())).when(service)
                .fetchBulkResultsPage(createCorpusSelectionRequest(null), 2);
        assertThatThrownBy(() -> service.selectAndSaveCorpusExamples(review.getId(), createCorpusSelectionRequest(null), EDITOR_AUTHORIZATION))
                .isInstanceOf(CorpusUnavailableException.class);
        verify(examples, never()).saveExamples(any(), any(), any());
    }

    @Test
    void handlesEmptySearchesWithoutSavingExamples() {
        doReturn(new CorpusSearchResponse(
                Corpus.LVK2022, "LVK2022", "vārds", 1, 2, 0, List.of())).when(service).fetchBulkResultsPage(createCorpusSelectionRequest(null), 1);
        service.selectAndSaveCorpusExamples(review.getId(), createCorpusSelectionRequest(null), EDITOR_AUTHORIZATION);
        assertThat(captureSavedCorpusSelection()).isEmpty();
    }

    @Test
    void rejectsClosedAndMissingReviewsBeforeCallingTheCorpus() {
        assertThatThrownBy(() -> service.selectAndSaveCorpusExamples(UUID.randomUUID(), createCorpusSelectionRequest(1), EDITOR_AUTHORIZATION))
                .isInstanceOf(NotFoundException.class);
        review.setStatus(ReviewStatus.NEEDS_EXPERT);
        assertThatThrownBy(() -> service.selectAndSaveCorpusExamples(review.getId(), createCorpusSelectionRequest(1), EDITOR_AUTHORIZATION))
                .isInstanceOf(ConflictException.class);
        verify(service, never()).searchExamples(anyString(), any(), anyInt(), anyBoolean(), anyString());
    }

    @Test
    void marksSavedOccurrencesInSearchResults() {
        UUID savedId = UUID.randomUUID();
        doReturn(createCorpusPage(1)).when(service).searchExamples("vārds", Corpus.LVK2022, 1, true, Corpus.LVK2022.apiUrl);
        when(examples.findSavedCorpusExamples(review.getId(), Corpus.LVK2022, List.of(1L, 2L)))
                .thenReturn(Map.of(2L, new CorpusSearchResponse.SavedExample(savedId, true, null)));

        var result = service.searchExamples(review.getId(), "vārds", Corpus.LVK2022, 1, true);

        assertThat(result.examples()).extracting(CorpusSearchResponse.CorpusExample::saved)
                .containsExactly(null, new CorpusSearchResponse.SavedExample(savedId, true, null));
    }
}
