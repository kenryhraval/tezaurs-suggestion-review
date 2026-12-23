package lv.tezaurs.tip.lexeme.service;

import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lv.tezaurs.tip.review.entity.Review;
import lv.tezaurs.tip.common.error.ConflictException;
import lv.tezaurs.tip.common.error.NotFoundException;
import lv.tezaurs.tip.lexeme.dto.LexemeResponse;
import lv.tezaurs.tip.lexeme.dto.SaveLexemeRequest;
import lv.tezaurs.tip.lexeme.entity.Lexeme;
import lv.tezaurs.tip.entry.service.EntryLookupService;
import lv.tezaurs.tip.lexeme.repository.LexemeRepository;
import lv.tezaurs.tip.review.service.ReviewAccessService;
import lv.tezaurs.tip.tezaurs.service.TezaursService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class LexemeService {
    private final EntryLookupService entryLookupService;
    private final LexemeRepository lexemeRepository;
    private final TezaursService tezaursService;
    private final ReviewAccessService reviewAccessService;

    @Transactional
    public LexemeResponse create(UUID reviewId, SaveLexemeRequest request, String username) {
        // Lock the review; requires status IN_PROGRESS, stage DRAFTING, type ENTRY and an edit lock that allows the user.
        Review review = reviewAccessService.getAndLockReview(reviewId);
        reviewAccessService.requireCanEditEntry(review, username);

        UUID entryId = entryLookupService.requireDraftEntry(reviewId).getId();

        validateReferences(request);

        List<Lexeme> existingLexemes = findLexemes(entryId);
        if (request.primary()) {
            existingLexemes.forEach(lexeme -> lexeme.setPrimary(false));
        }

        int orderNo = existingLexemes.stream()
                .mapToInt(Lexeme::getOrderNo)
                .max()
                .orElse(0) + 1;

        Lexeme lexeme = new Lexeme(entryId, orderNo);
        updateLexeme(lexeme, request);
        Lexeme savedLexeme = lexemeRepository.save(lexeme);

        return LexemeResponse.from(savedLexeme);
    }

    @Transactional
    public LexemeResponse update(
            UUID reviewId, UUID lexemeId, SaveLexemeRequest request, String username) {
        // Lock the review; requires status IN_PROGRESS, stage DRAFTING, type ENTRY and an edit lock that allows the user.
        Review review = reviewAccessService.getAndLockReview(reviewId);
        reviewAccessService.requireCanEditEntry(review, username);

        UUID entryId = entryLookupService.requireDraftEntry(reviewId).getId();
        Lexeme lexeme = requireLexeme(entryId, lexemeId);

        validateReferences(request);

        List<Lexeme> lexemes = findLexemes(entryId);
        if (!request.primary() && lexeme.isPrimary()) {
            throw new ConflictException("Vispirms izvēlieties citu galveno leksēmu.");
        }
        if (request.primary()) {
            lexemes.stream()
                    .filter(existing -> !existing.getId().equals(lexemeId))
                    .forEach(existing -> existing.setPrimary(false));
        }

        updateLexeme(lexeme, request);

        return LexemeResponse.from(lexeme);
    }

    @Transactional
    public void delete(UUID reviewId, UUID lexemeId, String username) {
        // Lock the review; requires status IN_PROGRESS, stage DRAFTING, type ENTRY and an edit lock that allows the user.
        Review review = reviewAccessService.getAndLockReview(reviewId);
        reviewAccessService.requireCanEditEntry(review, username);

        UUID entryId = entryLookupService.requireDraftEntry(reviewId).getId();
        Lexeme lexeme = requireLexeme(entryId, lexemeId);

        if (lexeme.isPrimary()) {
            throw new ConflictException("Pirms šīs leksēmas dzēšanas izvēlieties citu galveno leksēmu.");
        }

        lexemeRepository.delete(lexeme);
    }

    private void updateLexeme(Lexeme lexeme, SaveLexemeRequest request) {
        lexeme.update(request.lemma().trim(), request.primary(),
                request.roleId(), request.paradigmId(),
                clean(request.stem1()),
                clean(request.stem2()),
                clean(request.stem3()),
                lexeme.getOrderNo());
    }

    private void validateReferences(SaveLexemeRequest request) {
        if (!tezaursService.lexemeRoleExists(request.roleId())) {
            throw new ConflictException("Izvēlētā leksēmas loma šķirklī nav pieejama.");
        }
        if (request.paradigmId() != null && !tezaursService.paradigmExists(request.paradigmId())) {
            throw new ConflictException("Izvēlētā locīšanas paradigma nav pieejama.");
        }
    }

    private Lexeme requireLexeme(UUID entryId, UUID lexemeId) {
        return lexemeRepository.findByIdAndEntryId(lexemeId, entryId)
                .orElseThrow(() -> new NotFoundException("Leksēmas melnraksts netika atrasts."));
    }

    public List<LexemeResponse> listByEntry(UUID entryId) {
        return findLexemes(entryId).stream().map(LexemeResponse::from).toList();
    }

    public boolean hasOnePrimaryLexeme(UUID entryId) {
        return findLexemes(entryId).stream().filter(Lexeme::isPrimary).count() == 1;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void createInitialPrimaryLexeme(UUID entryId, String heading) {
        // No access check: the calling service has already locked and checked the review.
        lexemeRepository.save(new Lexeme(entryId, heading));
    }

    private List<Lexeme> findLexemes(UUID entryId) {
        return lexemeRepository.findAllByEntryIdOrderByOrderNoAscIdAsc(entryId);
    }

    private static String clean(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
