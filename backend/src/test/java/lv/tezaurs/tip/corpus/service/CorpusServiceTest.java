package lv.tezaurs.tip.corpus.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.LongStream;
import lv.tezaurs.tip.common.error.ConflictException;
import lv.tezaurs.tip.common.error.CorpusUnavailableException;
import lv.tezaurs.tip.corpus.dto.Corpus;
import lv.tezaurs.tip.corpus.dto.CorpusMatchCount;
import lv.tezaurs.tip.corpus.dto.CorpusSearchResponse;
import lv.tezaurs.tip.example.dto.SaveExampleRequest;
import lv.tezaurs.tip.corpus.dto.SelectCorpusExamplesRequest;
import lv.tezaurs.tip.example.service.ExampleService;
import lv.tezaurs.tip.review.entity.ReviewAction;
import lv.tezaurs.tip.review.service.ReviewAccessService;
import org.junit.jupiter.api.*;
import org.mockito.ArgumentCaptor;

class CorpusServiceTest {
    private static final String EDITOR_USERNAME = "editor";

    private final ExampleService examples = mock(ExampleService.class);
    private final ReviewAccessService access = mock(ReviewAccessService.class);
    private final UUID reviewId = UUID.randomUUID();
    private CorpusService service;

    // The service is a spy: the real CorpusService, except for the methods that call the corpus over HTTP,
    // which the tests replace. No real corpus is contacted.
    @BeforeEach
    void setUpCorpusSelection() {
        service = spy(new CorpusService(examples, access));
        // The perēklis has no saved examples yet and room for 200 more
        givenSavedCorpusTokens();
        when(examples.countRemainingExampleSlots(reviewId)).thenReturn(200L);
        // The corpus has 5 occurrences (tokens 1–5); a random sample returns them, up to the sample size.
        // Tests that need other results replace this.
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
    }

    @Test
    void rejectsSelectionWithoutAccessBeforeCallingTheCorpus() {
        doThrow(new ConflictException("refused"))
                .when(access).require(any(), eq(EDITOR_USERNAME), eq(ReviewAction.EDIT_EXAMPLES));
        var request = createCorpusSelectionRequest(3);

        assertThatThrownBy(() -> service.selectAndSaveCorpusExamples(reviewId, request, EDITOR_USERNAME))
                .isInstanceOf(ConflictException.class);

        verify(service, never()).fetchRandomSamplePage(any(), anyInt(), anyInt());
        verify(examples, never()).saveExamples(any(), any(), any());
    }

    @Test
    void rejectsRandomSelectionBeyondRemainingCapacityBeforeCallingTheCorpus() {
        when(examples.countRemainingExampleSlots(reviewId)).thenReturn(2L);
        var request = createCorpusSelectionRequest(3);

        assertThatThrownBy(() -> service.selectAndSaveCorpusExamples(reviewId, request, EDITOR_USERNAME))
                .isInstanceOf(ConflictException.class);

        verify(service, never()).fetchRandomSamplePage(any(), anyInt(), anyInt());
        verify(examples, never()).saveExamples(any(), any(), any());
    }

    @Test
    void randomSelectionAllowsForSavedExamplesAndFetchesOneServerSample() {
        givenSavedCorpusTokens(1L, 2L, 3L);

        service.selectAndSaveCorpusExamples(reviewId, createCorpusSelectionRequest(2), EDITOR_USERNAME);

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

        service.selectAndSaveCorpusExamples(reviewId, createCorpusSelectionRequest(50), EDITOR_USERNAME);

        assertThat(captureSavedCorpusSelection()).hasSize(50).extracting(SaveExampleRequest::tokenNumber).doesNotHaveDuplicates();
        verify(service, times(1)).fetchRandomSamplePage(any(), anyInt(), anyInt());
        verify(service, never()).searchExamples(anyString(), any(), anyInt(), anyBoolean(), anyString());
    }

    @Test
    void limitsTheSelectionWhenSavedExamplesDoNotMatchTheCurrentQuery() {
        givenSavedCorpusTokens(100L);

        service.selectAndSaveCorpusExamples(reviewId, createCorpusSelectionRequest(2), EDITOR_USERNAME);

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

        service.selectAndSaveCorpusExamples(reviewId, createCorpusSelectionRequest(3), EDITOR_USERNAME);

        assertThat(captureSavedCorpusSelection()).extracting(SaveExampleRequest::tokenNumber).containsExactlyInAnyOrder(4L, 5L, 6L);
        var operations = inOrder(service, examples);
        operations.verify(service).fetchRandomSamplePage(createCorpusSelectionRequest(3), 4, 2);
        operations.verify(examples).saveExamples(eq(reviewId), anyList(), eq(EDITOR_USERNAME));
    }

    @Test
    void doesNotSavePartialSelectionsWhenASampleBatchFails() {
        doReturn(new CorpusSearchResponse(Corpus.LVK2022, "LVK2022", "vārds", 1, 2, 3,
                List.of(createCorpusExample(1), createCorpusExample(2))))
                .when(service).fetchRandomSamplePage(createCorpusSelectionRequest(3), 3, 1);
        doThrow(new CorpusUnavailableException(new RuntimeException()))
                .when(service).fetchRandomSamplePage(createCorpusSelectionRequest(3), 3, 2);
        var request = createCorpusSelectionRequest(3);

        assertThatThrownBy(() -> service.selectAndSaveCorpusExamples(reviewId, request, EDITOR_USERNAME))
                .isInstanceOf(CorpusUnavailableException.class);
        verify(examples, never()).saveExamples(any(), any(), any());
    }

    @Test
    void returnsAllRemainingOccurrencesIfFewerThanRequestedAreAvailable() {
        givenSavedCorpusTokens(1L, 2L, 3L, 4L);

        service.selectAndSaveCorpusExamples(reviewId, createCorpusSelectionRequest(50), EDITOR_USERNAME);

        assertThat(captureSavedCorpusSelection()).extracting(SaveExampleRequest::tokenNumber).containsExactly(5L);
    }

    @Test
    void marksSavedOccurrencesInSearchResults() {
        UUID savedId = UUID.randomUUID();
        var page = new CorpusSearchResponse(Corpus.LVK2022, "LVK2022", "vārds", 1, 2, 5,
                List.of(createCorpusExample(1), createCorpusExample(2)));
        doReturn(page).when(service).searchExamples("vārds", Corpus.LVK2022, 1, true, Corpus.LVK2022.apiUrl);
        when(examples.findSavedCorpusExamples(reviewId, Corpus.LVK2022, List.of(1L, 2L)))
                .thenReturn(Map.of(2L, new CorpusSearchResponse.SavedExample(savedId, true, null)));

        var result = service.searchExamples(reviewId, "vārds", Corpus.LVK2022, 1, true);

        assertThat(result.examples()).extracting(CorpusSearchResponse.CorpusExample::saved)
                .containsExactly(null, new CorpusSearchResponse.SavedExample(savedId, true, null));
    }

    // Helpers

    // A corpus occurrence (search result) with the given token number; only the token matters in these tests
    private CorpusSearchResponse.CorpusExample createCorpusExample(long token) {
        return new CorpusSearchResponse.CorpusExample(token, "", "vārds", "", "Piemērs " + token,
                "Avots", "Avots", null, null, null);
    }

    // Pretends the perēklis already has these LVK2022 occurrences saved
    private void givenSavedCorpusTokens(Long... tokenNumbers) {
        when(examples.findSelectedTokenNumbersByReviewAndCorpus(reviewId, Corpus.LVK2022))
                .thenAnswer(call -> new HashSet<>(List.of(tokenNumbers)));
    }

    // "Atlasīt nejauši" for the word "vārds" in LVK2022, asking for the given number of examples
    private SelectCorpusExamplesRequest createCorpusSelectionRequest(Integer count) {
        return new SelectCorpusExamplesRequest(Corpus.LVK2022, "vārds", true, count);
    }

    // The examples the service passed to ExampleService for saving
    @SuppressWarnings("unchecked")
    private List<SaveExampleRequest> captureSavedCorpusSelection() {
        ArgumentCaptor<List<SaveExampleRequest>> selected = ArgumentCaptor.forClass(List.class);
        verify(examples).saveExamples(eq(reviewId), selected.capture(), eq(EDITOR_USERNAME));
        return selected.getValue();
    }
}
