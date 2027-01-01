package lv.tezaurs.tip.entry.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lv.tezaurs.tip.review.entity.Review;
import lv.tezaurs.tip.review.entity.ReviewStage;
import lv.tezaurs.tip.review.entity.ReviewStatus;
import lv.tezaurs.tip.review.entity.ReviewType;
import lv.tezaurs.tip.review.repository.ReviewRepository;
import lv.tezaurs.tip.common.error.ConflictException;
import lv.tezaurs.tip.entry.dto.SaveEntryRequest;
import lv.tezaurs.tip.entry.entity.Entry;
import lv.tezaurs.tip.entry.entity.EntryType;
import lv.tezaurs.tip.lexeme.entity.Lexeme;
import lv.tezaurs.tip.entry.repository.EntryRepository;
import lv.tezaurs.tip.lexeme.repository.LexemeRepository;
import lv.tezaurs.tip.lexeme.service.LexemeService;
import lv.tezaurs.tip.review.service.ReviewAccessService;
import lv.tezaurs.tip.tezaurs.service.TezaursService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class EntryServiceTest {
    private static final String EDITOR_USERNAME = "editor";

    private EntryRepository entryRepository;
    private LexemeRepository lexemeRepository;
    private ReviewRepository reviewRepository;
    private TezaursService tezaurs;
    private EntryService service;

    // The real services with mocked repositories; saving returns the saved object unchanged
    @BeforeEach
    void setUp() {
        entryRepository = mock(EntryRepository.class);
        lexemeRepository = mock(LexemeRepository.class);
        reviewRepository = mock(ReviewRepository.class);
        tezaurs = mock(TezaursService.class);
        var reviewAccessService = new ReviewAccessService(reviewRepository);
        var lexemeService = new LexemeService(new EntryLookupService(entryRepository), lexemeRepository,
                tezaurs, reviewAccessService);
        service = new EntryService(entryRepository, lexemeService, tezaurs, reviewAccessService);

        when(entryRepository.save(any(Entry.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(lexemeRepository.save(any(Lexeme.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
    }

    @Test
    void aMissingEntryIsNotReady() {
        UUID reviewId = UUID.randomUUID();

        assertThat(service.isReady(reviewId)).isFalse();
        verifyNoInteractions(lexemeRepository);
    }

    @Test
    void readinessRequiresExactlyOnePrimaryLexeme() {
        UUID reviewId = UUID.randomUUID();
        Entry entry = new Entry(reviewId, "jauns vārds", 1);
        Lexeme firstLexeme = new Lexeme(entry.getId(), 1);
        Lexeme secondLexeme = new Lexeme(entry.getId(), 2);
        when(entryRepository.findByReviewId(reviewId)).thenReturn(Optional.of(entry));
        when(lexemeRepository.findAllByEntryIdOrderByOrderNoAscIdAsc(entry.getId()))
                .thenReturn(List.of(firstLexeme, secondLexeme));

        // No primary lexeme
        assertThat(service.isReady(reviewId)).isFalse();
        // One
        firstLexeme.setPrimary(true);
        assertThat(service.isReady(reviewId)).isTrue();
        // Two
        secondLexeme.setPrimary(true);
        assertThat(service.isReady(reviewId)).isFalse();
    }

    @Test
    void createsAnEntryWithItsFirstPrimaryLexeme() {
        Review review = createEditableEntryReview();
        when(reviewRepository.findLockedById(review.getId())).thenReturn(Optional.of(review));
        when(entryRepository.findByReviewId(review.getId())).thenReturn(Optional.empty());

        when(tezaurs.maximumHomonymNumber("jauns vārds")).thenReturn(2);
        Entry otherDraft = mock(Entry.class);
        when(otherDraft.getHomonymNo()).thenReturn(4);
        when(entryRepository.findFirstByHeadingOrderByHomonymNoDesc("jauns vārds"))
                .thenReturn(Optional.of(otherDraft));

        service.ensureDraftExists(review.getId(), EDITOR_USERNAME);

        var savedEntry = ArgumentCaptor.forClass(Entry.class);
        var savedLexeme = ArgumentCaptor.forClass(Lexeme.class);
        verify(entryRepository).save(savedEntry.capture());
        verify(lexemeRepository).save(savedLexeme.capture());
        Entry entry = savedEntry.getValue();
        Lexeme lexeme = savedLexeme.getValue();
        assertThat(entry.getHeading()).isEqualTo("jauns vārds");
        assertThat(entry.getType()).isEqualTo(EntryType.WORD);
        assertThat(entry.humanKey()).isEqualTo("jauns vārds:5");
        assertThat(entry.getNotes()).isNull();
        assertThat(lexeme.getEntryId()).isEqualTo(entry.getId());
        assertThat(lexeme.getLemma()).isEqualTo("jauns vārds");
        assertThat(lexeme.isPrimary()).isTrue();
    }

    @Test
    void editingKeepsTheHomonymNumberOfAnUnchangedHeading() {
        Review review = createEditableEntryReview();
        Entry entry = editableEntryWithHomonymNumber(review, 2);
        var request = new SaveEntryRequest(
                "jauns vārds", EntryType.WORD, null, null, null, null, "updated note");

        var response = service.update(review.getId(), request, EDITOR_USERNAME);

        assertThat(response.notes()).isEqualTo("updated note");
        assertThat(response.humanKey()).isEqualTo("jauns vārds:2");
        verifyNoInteractions(tezaurs);
        verify(entryRepository, never()).findFirstByHeadingOrderByHomonymNoDesc(any());
    }

    @Test
    void renamingAssignsTheNextFreeHomonymNumberOfTheNewHeading() {
        Review review = createEditableEntryReview();
        editableEntryWithHomonymNumber(review, 2);
        when(tezaurs.maximumHomonymNumber("labots vārds")).thenReturn(3);
        var request = new SaveEntryRequest(
                "labots vārds", EntryType.WORD, null, null, null, null, null);

        var response = service.update(review.getId(), request, EDITOR_USERNAME);

        assertThat(response.humanKey()).isEqualTo("labots vārds:4");
    }

    private Entry editableEntryWithHomonymNumber(Review review, int homonymNo) {
        Entry entry = new Entry(review.getId(), "jauns vārds", 1);
        entry.update("jauns vārds", homonymNo, EntryType.WORD, null, null, null, null, null);
        when(reviewRepository.findLockedById(review.getId())).thenReturn(Optional.of(review));
        when(entryRepository.findByReviewId(review.getId())).thenReturn(Optional.of(entry));
        when(lexemeRepository.findAllByEntryIdOrderByOrderNoAscIdAsc(entry.getId()))
                .thenReturn(List.of(createPrimaryLexeme("jauns vārds")));
        return entry;
    }

    @Test
    void reusesAnExistingDraftWithoutOverwritingItsEdits() {
        Review review = createEditableEntryReview();
        Entry entry = new Entry(review.getId(), "jauns vārds", 1);
        entry.update("edited heading", 2, EntryType.WORD, null, null, null, null, "saved note");
        when(reviewRepository.findLockedById(review.getId())).thenReturn(Optional.of(review));
        when(entryRepository.findByReviewId(review.getId())).thenReturn(Optional.of(entry));

        service.ensureDraftExists(review.getId(), EDITOR_USERNAME);

        assertThat(entry.getHeading()).isEqualTo("edited heading");
        assertThat(entry.getNotes()).isEqualTo("saved note");
        verify(entryRepository, never()).save(any());
        verifyNoInteractions(lexemeRepository);
    }

    @Test
    void onlyANewEntryGetsAnEntryDraft() {
        Review review = createEditableEntryReview();
        review.setType(ReviewType.SENSE);   // a new sense of an existing entry
        review.setMatchedEntryId(42);
        when(reviewRepository.findLockedById(review.getId())).thenReturn(Optional.of(review));
        UUID reviewId = review.getId();

        assertThatThrownBy(() -> service.ensureDraftExists(reviewId, EDITOR_USERNAME))
                .isInstanceOf(ConflictException.class);
        verify(entryRepository, never()).save(any());
    }

    // Helpers

    // A new entry perēklis in progress at the drafting stage
    private static Review createEditableEntryReview() {
        Review review = new Review("jauns vārds", ReviewStatus.IN_PROGRESS, "review01");
        review.setType(ReviewType.ENTRY);
        review.setStage(ReviewStage.DRAFTING);
        return review;
    }

    // A primary lexeme with this lemma
    private static Lexeme createPrimaryLexeme(String lemma) {
        Lexeme lexeme = new Lexeme(UUID.randomUUID(), 1);
        lexeme.update(lemma, true, 1, 10, "jaun", null, null, 1);
        return lexeme;
    }
}
