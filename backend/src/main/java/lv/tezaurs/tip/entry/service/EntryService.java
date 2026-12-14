package lv.tezaurs.tip.entry.service;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lv.tezaurs.tip.review.entity.Review;
import lv.tezaurs.tip.common.error.NotFoundException;
import lv.tezaurs.tip.entry.dto.EntryResponse;
import lv.tezaurs.tip.entry.dto.SaveEntryRequest;
import lv.tezaurs.tip.entry.entity.Entry;
import lv.tezaurs.tip.entry.entity.Lexeme;
import lv.tezaurs.tip.entry.repository.EntryRepository;
import lv.tezaurs.tip.entry.repository.LexemeRepository;
import lv.tezaurs.tip.review.service.ReviewEditService;
import lv.tezaurs.tip.tezaurs.service.TezaursService;
import lv.tezaurs.tip.tezaurs.service.TezaursFlagService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class EntryService {
    private final EntryRepository entryRepository;
    private final LexemeRepository lexemeRepository;
    private final TezaursService tezaursService;
    private final TezaursFlagService tezaursFlagService;
    private final ReviewEditService reviewEditService;

    @Transactional(readOnly = true)
    public Optional<EntryResponse> find(UUID reviewId) {
        reviewEditService.getRequiredReview(reviewId);

        return entryRepository.findByReviewId(reviewId)
                .map(entry -> EntryResponse.from(entry,
                        lexemeRepository.findAllByEntryIdOrderByOrderNoAscIdAsc(entry.getId())));
    }

    @Transactional(readOnly = true)
    public boolean isReady(UUID reviewId) {
        Optional<Entry> savedEntry = entryRepository.findByReviewId(reviewId);

        if (savedEntry.isEmpty()) {
            return false;
        }

        Entry entry = savedEntry.get();
        List<Lexeme> lexemes = lexemeRepository.findAllByEntryIdOrderByOrderNoAscIdAsc(entry.getId());
        long primaryLexemeCount = lexemes.stream()
                .filter(Lexeme::isPrimary)
                .count();

        return primaryLexemeCount == 1;
    }

    @Transactional
    public EntryResponse create(UUID reviewId, String authorization) {
        Review review = reviewEditService.lockRequiredReview(reviewId);
        reviewEditService.requireCanEditEntry(review, authorization);
        Optional<Entry> existing = entryRepository.findByReviewId(reviewId);

        if (existing.isPresent()) {
            Entry entry = existing.get();
            List<Lexeme> lexemes = lexemeRepository.findAllByEntryIdOrderByOrderNoAscIdAsc(entry.getId());
            return EntryResponse.from(entry, lexemes);
        }

        String heading = review.getReviewedTerm().trim();
        int homonymNo = nextHomonymNumber(heading);
        Entry entry = new Entry(reviewId, heading, homonymNo);
        Entry savedEntry = entryRepository.save(entry);

        Lexeme primaryLexeme = new Lexeme(savedEntry.getId(), heading);
        Lexeme savedLexeme = lexemeRepository.save(primaryLexeme);

        return EntryResponse.from(savedEntry, List.of(savedLexeme));
    }

    @Transactional
    public EntryResponse update(UUID reviewId, SaveEntryRequest request, String authorization) {
        Review review = reviewEditService.lockRequiredReview(reviewId);
        reviewEditService.requireCanEditEntry(review, authorization);
        Entry entry = entryRepository.findByReviewId(reviewId)
                .orElseThrow(() -> new NotFoundException("Šķirkļa melnraksts netika atrasts."));

        tezaursFlagService.validate("E", request.flags());

        updateEntry(entry, request, entry.getHomonymNo());

        List<Lexeme> lexemes = lexemeRepository
                .findAllByEntryIdOrderByOrderNoAscIdAsc(entry.getId());

        return EntryResponse.from(entry, lexemes);
    }

    private void updateEntry(Entry entry, SaveEntryRequest request, int homonymNo) {
        String heading = request.heading().trim();

        entry.update(heading, homonymNo, request.type(),
                clean(request.etymology()), clean(request.normativeComment()),
                clean(request.scientificName()), clean(request.source()), clean(request.notes()),
                request.flags());
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void deleteDraftForReview(UUID reviewId) {
        entryRepository.deleteForReview(reviewId);
    }

    private int nextHomonymNumber(String heading) {
        int tezaursMaximum = tezaursService.maximumHomonymNumber(heading);
        int draftMaximum = entryRepository
                .findFirstByHeadingOrderByHomonymNoDesc(heading)
                .map(Entry::getHomonymNo)
                .orElse(0);

        return Math.max(tezaursMaximum, draftMaximum) + 1;
    }

    static String clean(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }

        return value.trim();
    }
}
