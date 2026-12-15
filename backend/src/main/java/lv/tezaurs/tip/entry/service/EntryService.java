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
import lv.tezaurs.tip.lexeme.dto.LexemeResponse;
import lv.tezaurs.tip.entry.repository.EntryRepository;
import lv.tezaurs.tip.lexeme.service.LexemeService;
import lv.tezaurs.tip.review.service.ReviewAccessService;
import lv.tezaurs.tip.tezaurs.service.TezaursService;
import lv.tezaurs.tip.tezaurs.service.TezaursFlagService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class EntryService {
    private final EntryRepository entryRepository;
    private final LexemeService lexemeService;
    private final TezaursService tezaursService;
    private final TezaursFlagService tezaursFlagService;
    private final ReviewAccessService reviewAccessService;

    @Transactional(readOnly = true)
    public Optional<EntryResponse> find(UUID reviewId) {
        reviewAccessService.getRequiredReview(reviewId);

        return entryRepository.findByReviewId(reviewId)
                .map(entry -> EntryResponse.from(entry,
                        lexemeService.listByEntry(entry.getId())));
    }

    @Transactional(readOnly = true)
    public boolean isReady(UUID reviewId) {
        Optional<Entry> savedEntry = entryRepository.findByReviewId(reviewId);

        if (savedEntry.isEmpty()) {
            return false;
        }

        return lexemeService.hasOnePrimaryLexeme(savedEntry.get().getId());
    }

    @Transactional
    public EntryResponse create(UUID reviewId, String authorization) {
        Review review = reviewAccessService.lockRequiredReview(reviewId);
        reviewAccessService.requireCanEditEntry(review, authorization);
        Optional<Entry> existing = entryRepository.findByReviewId(reviewId);

        if (existing.isPresent()) {
            Entry entry = existing.get();
            return EntryResponse.from(entry, lexemeService.listByEntry(entry.getId()));
        }

        String heading = review.getReviewedTerm().trim();
        int homonymNo = nextHomonymNumber(heading);
        Entry entry = new Entry(reviewId, heading, homonymNo);
        Entry savedEntry = entryRepository.save(entry);

        LexemeResponse primaryLexeme = lexemeService.createInitialPrimaryLexeme(savedEntry.getId(), heading);
        return EntryResponse.from(savedEntry, List.of(primaryLexeme));
    }

    @Transactional
    public EntryResponse update(UUID reviewId, SaveEntryRequest request, String authorization) {
        Review review = reviewAccessService.lockRequiredReview(reviewId);
        reviewAccessService.requireCanEditEntry(review, authorization);
        Entry entry = entryRepository.findByReviewId(reviewId)
                .orElseThrow(() -> new NotFoundException("Šķirkļa melnraksts netika atrasts."));

        tezaursFlagService.validate("E", request.flags());

        updateEntry(entry, request, entry.getHomonymNo());

        return EntryResponse.from(entry, lexemeService.listByEntry(entry.getId()));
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

    private static String clean(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }

        return value.trim();
    }
}
