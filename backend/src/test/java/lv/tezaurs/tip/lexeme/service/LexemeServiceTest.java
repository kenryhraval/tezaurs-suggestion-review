package lv.tezaurs.tip.lexeme.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lv.tezaurs.tip.review.entity.Review;
import lv.tezaurs.tip.review.entity.ReviewStage;
import lv.tezaurs.tip.review.entity.ReviewStatus;
import lv.tezaurs.tip.review.entity.ReviewType;
import lv.tezaurs.tip.review.repository.ReviewRepository;
import lv.tezaurs.tip.common.error.ConflictException;
import lv.tezaurs.tip.lexeme.dto.SaveLexemeRequest;
import lv.tezaurs.tip.entry.entity.Entry;
import lv.tezaurs.tip.lexeme.entity.Lexeme;
import lv.tezaurs.tip.entry.repository.EntryRepository;
import lv.tezaurs.tip.entry.service.EntryLookupService;
import lv.tezaurs.tip.lexeme.repository.LexemeRepository;
import lv.tezaurs.tip.review.service.ReviewAccessService;
import lv.tezaurs.tip.tezaurs.service.TezaursService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockMakers;

class LexemeServiceTest {
    private static final String EDITOR_USERNAME = "editor";

    private EntryRepository entryRepository;
    private LexemeRepository lexemeRepository;
    private ReviewRepository reviewRepository;
    private LexemeService service;

    // The real service with mocked repositories; lexeme role 1 and paradigm 10 exist in Tēzaurs
    @BeforeEach
    void setUp() {
        entryRepository = mock(EntryRepository.class, withSettings().mockMaker(MockMakers.PROXY));
        lexemeRepository = mock(LexemeRepository.class, withSettings().mockMaker(MockMakers.PROXY));
        reviewRepository = mock(ReviewRepository.class, withSettings().mockMaker(MockMakers.PROXY));
        TezaursService tezaurs = mock(TezaursService.class);
        service = new LexemeService(new EntryLookupService(entryRepository), lexemeRepository,
                tezaurs, new ReviewAccessService(reviewRepository));

        when(tezaurs.lexemeRoleExists(1)).thenReturn(true);
        when(tezaurs.paradigmExists(10)).thenReturn(true);
        when(lexemeRepository.save(any(Lexeme.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
    }

    @Test
    void createsLexemesSeparatelyFromTheEntry() {
        Review review = createEditableEntryReview();
        Entry entry = createEntry(review.getId());
        Lexeme primary = createLexeme(entry.getId(), "jauns vārds", true, 1);
        stubEntryAndLexemes(review, entry, List.of(primary));

        var response = service.create(review.getId(), createLexemeRequest("jaunvārds", false), EDITOR_USERNAME);

        assertThat(response.lemma()).isEqualTo("jaunvārds");
        assertThat(response.primary()).isFalse();
    }

    @Test
    void selectingAPrimaryLexemeDemotesThePreviousOne() {
        Review review = createEditableEntryReview();
        Entry entry = createEntry(review.getId());
        Lexeme oldPrimary = createLexeme(entry.getId(), "jauns vārds", true, 1);
        Lexeme newPrimary = createLexeme(entry.getId(), "jaunvārds", false, 2);
        stubEntryAndLexemes(review, entry, List.of(oldPrimary, newPrimary));
        when(lexemeRepository.findByIdAndEntryId(newPrimary.getId(), entry.getId()))
                .thenReturn(Optional.of(newPrimary));

        service.update(review.getId(), newPrimary.getId(), createLexemeRequest("jaunvārds", true), EDITOR_USERNAME);

        assertThat(oldPrimary.isPrimary()).isFalse();
        assertThat(newPrimary.isPrimary()).isTrue();
    }

    @Test
    void doesNotDeleteThePrimaryLexeme() {
        Review review = createEditableEntryReview();
        Entry entry = createEntry(review.getId());
        Lexeme primary = createLexeme(entry.getId(), "jauns vārds", true, 1);
        stubEntryAndLexemes(review, entry, List.of(primary));
        when(lexemeRepository.findByIdAndEntryId(primary.getId(), entry.getId()))
                .thenReturn(Optional.of(primary));
        UUID reviewId = review.getId();
        UUID lexemeId = primary.getId();

        assertThatThrownBy(() -> service.delete(reviewId, lexemeId, EDITOR_USERNAME))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    void completedReviewsDoNotAllowLexemeChanges() {
        Review review = createEditableEntryReview();
        review.setStatus(ReviewStatus.COMPLETED);
        when(reviewRepository.findLockedById(review.getId())).thenReturn(Optional.of(review));
        UUID reviewId = review.getId();
        var request = createLexemeRequest("vārds", false);

        assertThatThrownBy(() -> service.create(reviewId, request, EDITOR_USERNAME))
                .isInstanceOf(ConflictException.class);
    }

    // Helpers

    // The mocked repositories return this perēklis, its entry and the entry's lexemes
    private void stubEntryAndLexemes(Review review, Entry entry, List<Lexeme> lexemes) {
        when(reviewRepository.findLockedById(review.getId())).thenReturn(Optional.of(review));
        when(entryRepository.findByReviewId(review.getId())).thenReturn(Optional.of(entry));
        when(lexemeRepository.findAllByEntryIdOrderByOrderNoAscIdAsc(entry.getId())).thenReturn(lexemes);
    }

    // A new entry perēklis in progress at the drafting stage
    private static Review createEditableEntryReview() {
        Review review = new Review("jauns vārds", ReviewStatus.IN_PROGRESS, "review01");
        review.setType(ReviewType.ENTRY);
        review.setStage(ReviewStage.DRAFTING);
        return review;
    }

    // The entry draft of the perēklis
    private static Entry createEntry(UUID reviewId) {
        return new Entry(reviewId, "jauns vārds", 1);
    }

    // A saved lexeme of the entry
    private static Lexeme createLexeme(UUID entryId, String lemma, boolean primary, int orderNo) {
        Lexeme lexeme = new Lexeme(entryId, orderNo);
        lexeme.update(lemma, primary, 1, 10, null, null, null, orderNo);
        return lexeme;
    }

    // The data of the lexeme form
    private static SaveLexemeRequest createLexemeRequest(String lemma, boolean primary) {
        return new SaveLexemeRequest(lemma, primary, 1, 10, null, null, null);
    }
}
