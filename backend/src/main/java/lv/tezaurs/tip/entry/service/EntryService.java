package lv.tezaurs.tip.entry.service;

import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lv.tezaurs.tip.common.error.ConflictException;
import lv.tezaurs.tip.common.error.NotFoundException;
import lv.tezaurs.tip.entry.dto.EntryResponse;
import lv.tezaurs.tip.entry.dto.SaveEntryRequest;
import lv.tezaurs.tip.entry.entity.Entry;
import lv.tezaurs.tip.entry.repository.EntryRepository;
import lv.tezaurs.tip.lexeme.service.LexemeService;
import lv.tezaurs.tip.review.entity.Review;
import lv.tezaurs.tip.review.entity.ReviewAction;
import lv.tezaurs.tip.review.entity.ReviewType;
import lv.tezaurs.tip.review.service.ReviewAccessService;
import lv.tezaurs.tip.tezaurs.service.TezaursService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class EntryService {
    private final EntryRepository entryRepository;
    private final LexemeService lexemeService;
    private final TezaursService tezaursService;
    private final ReviewAccessService reviewAccessService;

    @Transactional(readOnly = true)
    public Optional<EntryResponse> find(UUID reviewId) {
        reviewAccessService.getReview(reviewId);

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
    public void ensureDraftExists(UUID reviewId, String username) {
        Review review = reviewAccessService.getAndLockReview(reviewId);
        reviewAccessService.require(review, username, ReviewAction.EDIT_DRAFT);

        if (review.getType() != ReviewType.ENTRY) {
            throw new ConflictException("Šķirkļa melnraksts ir tikai jauna šķirkļa perēklim.");
        }

        if (entryRepository.findByReviewId(reviewId).isPresent()) {
            return;
        }

        String heading = review.getReviewedTerm().trim();
        int homonymNo = nextHomonymNumber(heading);
        Entry entry = new Entry(reviewId, heading, homonymNo);
        Entry savedEntry = entryRepository.save(entry);

        lexemeService.createInitialPrimaryLexeme(savedEntry.getId(), heading);
    }

    @Transactional
    public EntryResponse update(UUID reviewId, SaveEntryRequest request, String username) {
        Review review = reviewAccessService.getAndLockReview(reviewId);
        reviewAccessService.require(review, username, ReviewAction.EDIT_DRAFT);

        // The draft exists only for type ENTRY.
        Entry entry = entryRepository.findByReviewId(reviewId)
                .orElseThrow(() -> new NotFoundException("Šķirkļa melnraksts netika atrasts."));

        // A new heading gets the next free homonym number for that heading.
        String heading = request.heading().trim();
        int homonymNo = heading.equals(entry.getHeading()) ? entry.getHomonymNo() : nextHomonymNumber(heading);
        updateEntry(entry, request, homonymNo);

        return EntryResponse.from(entry, lexemeService.listByEntry(entry.getId()));
    }

    private void updateEntry(Entry entry, SaveEntryRequest request, int homonymNo) {
        String heading = request.heading().trim();

        entry.update(heading, homonymNo, request.type(),
                clean(request.etymology()), clean(request.normativeComment()),
                clean(request.scientificName()), clean(request.source()), clean(request.notes()));
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void deleteDraftForReview(UUID reviewId) {
        // No access check: the calling service has already locked and checked the review.
        entryRepository.findByReviewId(reviewId).ifPresent(entryRepository::delete);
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
