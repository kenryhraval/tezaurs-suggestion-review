package lv.tezaurs.tip.suggestion.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;
import lv.tezaurs.tip.review.entity.ReviewStatus;
import lv.tezaurs.tip.review.service.ReviewService;
import lv.tezaurs.tip.suggestion.job.SuggestionImportJob;
import lv.tezaurs.tip.suggestion.entity.IncubatorSuggestion;
import lv.tezaurs.tip.suggestion.repository.IncubatorSuggestionRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class SuggestionServiceTest {
    private final IncubatorSuggestionRepository suggestionRepository = mock(IncubatorSuggestionRepository.class);
    private final ReviewService reviewService = mock(ReviewService.class);
    private final SuggestionService service = new SuggestionService(
            suggestionRepository, reviewService);

    @Test
    void countsSuggestionsButExcludesNewAndTrashFromReviewCount() {
        when(suggestionRepository.count()).thenReturn(3727L);
        when(reviewService.countProcessedReviews()).thenReturn(2996L);

        var counts = service.counts();

        assertThat(counts.suggestions()).isEqualTo(3727L);
        assertThat(counts.reviews()).isEqualTo(2996L);
    }

    @ParameterizedTest
    @CsvSource(value = {
            "0,NEW", "1,READY_FOR_REVIEW", "2,GARBAGE", "3,READY_FOR_REVIEW", "4,READY_FOR_REVIEW",
            "5,READY_FOR_REVIEW", "6,READY_FOR_REVIEW", "7,READY_FOR_REVIEW", "8,READY_FOR_REVIEW",
            "NULL,NEW", "83,NEW", "-1,NEW"
    }, nullValues = "NULL")
    void importsLegacyStatusWithoutInventingAnAuthorOrChecks(Integer sourceStatus, ReviewStatus expectedStatus) {
        IncubatorSuggestion suggestion = new IncubatorSuggestion(42, "vārds", "skaidrojums", sourceStatus);
        when(suggestionRepository.findUnlinked()).thenReturn(List.of(suggestion));

        assertThat(service.importSuggestions()).isEqualTo(1);

        verify(reviewService).createFromSuggestion("vārds", expectedStatus, suggestion);
    }

    @Test
    void preservesSubmittedTermsLongerThan255Characters() {
        String submittedTerm = "Garš iesniegtais teksts. ".repeat(20);
        var suggestion = new IncubatorSuggestion(42, submittedTerm, "skaidrojums", 0);
        when(suggestionRepository.findUnlinked()).thenReturn(List.of(suggestion));

        assertThat(service.importSuggestions()).isEqualTo(1);

        verify(reviewService).createFromSuggestion(submittedTerm, ReviewStatus.NEW, suggestion);
    }

    @Test
    void doesNotCreateReviewsWhenEverySuggestionIsAlreadyLinked() {
        when(suggestionRepository.findUnlinked()).thenReturn(List.of());

        assertThat(service.importSuggestions()).isZero();

        verifyNoInteractions(reviewService);
    }

    @Test
    void scheduledJobDelegatesToTheTransactionalImporter() {
        SuggestionService importer = mock(SuggestionService.class);
        when(importer.importSuggestions()).thenReturn(3, 0);
        SuggestionImportJob job = new SuggestionImportJob(importer);

        job.importSuggestions();
        job.importSuggestions();

        verify(importer, times(2)).importSuggestions();
    }
}
