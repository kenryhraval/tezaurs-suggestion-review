package lv.tezaurs.tip.suggestion.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import lv.tezaurs.tip.review.entity.ReviewStatus;
import lv.tezaurs.tip.review.service.ReviewService;
import lv.tezaurs.tip.suggestion.dto.SuggestionCountsResponse;
import lv.tezaurs.tip.suggestion.repository.IncubatorSuggestionRepository;
import lv.tezaurs.tip.suggestion.repository.SuggestionImportRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Slf4j
public class SuggestionService {
    private final SuggestionImportRepository suggestionImportRepository;
    private final IncubatorSuggestionRepository incubatorSuggestionRepository;
    private final ReviewService reviewService;

    @Transactional(readOnly = true)
    public SuggestionCountsResponse counts() {
        return new SuggestionCountsResponse(incubatorSuggestionRepository.count(),
                reviewService.countProcessedReviews());
    }

    @Transactional
    public int importSuggestions() {
        if (!suggestionImportRepository.tryAcquireImportLock()) {
            return 0;
        }

        var suggestions = suggestionImportRepository.findUnlinkedSuggestions();
        for (var source : suggestions) {
            reviewService.createFromSuggestion(source.lemma(), statusFromLegacySuggestion(source.id(), source.status()),
                    incubatorSuggestionRepository.getReferenceById(source.id()));
        }

        return suggestions.size();
    }

    private ReviewStatus statusFromLegacySuggestion(Integer suggestionId, Integer status) {
        if (status == null) {
            return ReviewStatus.NEW;
        }
        if (status < 0 || status > 8) {
            log.warn("Suggestion {} has unknown legacy status {}; importing as NEW", suggestionId, status);
            return ReviewStatus.NEW;
        }

        return switch (status) {
            case 0 -> ReviewStatus.NEW;
            case 1 -> ReviewStatus.READY_FOR_REVIEW;
            case 2 -> ReviewStatus.GARBAGE;
            case 3 -> ReviewStatus.COMPLETED;
            // Legacy Apstrādē does not carry an assignee into TIPS, so it returns to the queue.
            case 4 -> ReviewStatus.READY_FOR_REVIEW;
            case 5 -> ReviewStatus.INVENTED;
            case 6 -> ReviewStatus.ALREADY_EXISTS;
            case 7 -> ReviewStatus.INSUFFICIENT_DATA;
            case 8 -> ReviewStatus.NEEDS_EXPERT;
            default -> ReviewStatus.NEW;
        };
    }
}
