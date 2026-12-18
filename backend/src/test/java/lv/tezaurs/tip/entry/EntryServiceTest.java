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
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import lv.tezaurs.tip.user.service.CurrentUserService;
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
import lv.tezaurs.tip.tezaurs.service.TezaursFlagService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;

class EntryServiceTest {
    private EntryRepository entryRepository;
    private LexemeRepository lexemeRepository;
    private ReviewRepository reviewRepository;
    private TezaursService tezaurs;
    private TezaursFlagService flagService;
    private EntryService service;

    @BeforeEach
    void setUp() {
        entryRepository = mock(EntryRepository.class);
        lexemeRepository = mock(LexemeRepository.class);
        reviewRepository = mock(ReviewRepository.class);
        tezaurs = mock(TezaursService.class);
        flagService = mock(TezaursFlagService.class);
        var reviewAccessService = new ReviewAccessService(reviewRepository, new CurrentUserService());
        var lexemeService = new LexemeService(new EntryLookupService(entryRepository), lexemeRepository,
                tezaurs, flagService, reviewAccessService);
        service = new EntryService(entryRepository, lexemeService, tezaurs, flagService, reviewAccessService);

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

        assertThat(service.isReady(reviewId)).isFalse();
        firstLexeme.setPrimary(true);
        assertThat(service.isReady(reviewId)).isTrue();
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

        service.ensureDraftExists(review.getId(), "editor");

        var savedEntry = ArgumentCaptor.forClass(Entry.class);
        var savedLexeme = ArgumentCaptor.forClass(Lexeme.class);
        verify(entryRepository).save(savedEntry.capture());
        verify(lexemeRepository).save(savedLexeme.capture());
        Entry entry = savedEntry.getValue();
        Lexeme lexeme = savedLexeme.getValue();
        assertThat(entry.getHeading()).isEqualTo("jauns vārds");
        assertThat(entry.getType()).isEqualTo(EntryType.WORD);
        assertThat(entry.humanKey()).isEqualTo("jauns vārds:5");
        assertThat(entry.getFlags()).isEmpty();
        assertThat(entry.getNotes()).isNull();
        assertThat(lexeme.getEntryId()).isEqualTo(entry.getId());
        assertThat(lexeme.getLemma()).isEqualTo("jauns vārds");
        assertThat(lexeme.isPrimary()).isTrue();
        verifyNoInteractions(flagService);
    }

    @ParameterizedTest
    @ValueSource(strings = {"jauns vārds", "labots vārds"})
    void editingPreservesTheAssignedHomonymNumber(String heading) {
        Review review = createEditableEntryReview();
        Entry entry = new Entry(review.getId(), "jauns vārds", 1);
        entry.update("jauns vārds", 2, EntryType.WORD, null, null, null, null, null, Map.of());
        when(reviewRepository.findLockedById(review.getId())).thenReturn(Optional.of(review));
        when(entryRepository.findByReviewId(review.getId())).thenReturn(Optional.of(entry));
        when(lexemeRepository.findAllByEntryIdOrderByOrderNoAscIdAsc(entry.getId()))
                .thenReturn(List.of(createPrimaryLexeme("jauns vārds")));
        var request = new SaveEntryRequest(
                heading, EntryType.WORD, null, null, null, null, "updated note", Map.of());

        var response = service.update(review.getId(), request, "editor");

        assertThat(response.heading()).isEqualTo(heading);
        assertThat(response.notes()).isEqualTo("updated note");
        assertThat(response.humanKey()).isEqualTo(heading + ":2");
        verifyNoInteractions(tezaurs);
        verify(entryRepository, never()).findFirstByHeadingOrderByHomonymNoDesc(any());
    }

    @Test
    void reusesAnExistingDraftWithoutOverwritingItsEdits() {
        Review review = createEditableEntryReview();
        Entry entry = new Entry(review.getId(), "jauns vārds", 1);
        entry.update("edited heading", 2, EntryType.WORD, null, null, null, null, "saved note", Map.of());
        when(reviewRepository.findLockedById(review.getId())).thenReturn(Optional.of(review));
        when(entryRepository.findByReviewId(review.getId())).thenReturn(Optional.of(entry));
        service.ensureDraftExists(review.getId(), "editor");

        assertThat(entry.getHeading()).isEqualTo("edited heading");
        assertThat(entry.getNotes()).isEqualTo("saved note");
        verify(entryRepository, never()).save(any());
        verifyNoInteractions(lexemeRepository);
    }

    private static Review createEditableEntryReview() {
        Review review = new Review("jauns vārds", ReviewStatus.IN_PROGRESS, "review01");
        review.setType(ReviewType.ENTRY);
        review.setStage(ReviewStage.DRAFTING);
        return review;
    }

    private static Lexeme createPrimaryLexeme(String lemma) {
        Lexeme lexeme = new Lexeme(UUID.randomUUID(), 1);
        lexeme.update(lemma, true, 1, 10, "jaun", null, null,
                List.of(), Map.of(), 1);
        return lexeme;
    }

    @Test
    void existingEntriesStayReadOnlyEvenWhenSenseEditingWasChosen() {
        Review review = createEditableEntryReview();
        review.setType(ReviewType.SENSE);
        review.setMatchedEntryId(42);
        when(reviewRepository.findLockedById(review.getId())).thenReturn(Optional.of(review));
        when(reviewRepository.findById(review.getId())).thenReturn(Optional.of(review));
        assertThat(service.find(review.getId())).isEmpty();
        assertThatThrownBy(() -> service.ensureDraftExists(review.getId(), "editor")).isInstanceOf(ConflictException.class);
        var request = new SaveEntryRequest("existing", EntryType.WORD, null, null, null, null, null, Map.of());
        assertThatThrownBy(() -> service.update(review.getId(), request, "editor")).isInstanceOf(ConflictException.class);
        verify(entryRepository, never()).save(any());
    }

}
