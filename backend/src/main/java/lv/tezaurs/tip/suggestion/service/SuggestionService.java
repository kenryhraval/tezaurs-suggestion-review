package lv.tezaurs.tip.suggestion.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import lv.tezaurs.tip.review.entity.ReviewStatus;
import lv.tezaurs.tip.review.service.ReviewService;
import lv.tezaurs.tip.suggestion.dto.SuggestionCountsResponse;
import lv.tezaurs.tip.suggestion.repository.IncubatorSuggestionRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Slf4j
public class SuggestionService {
    private final IncubatorSuggestionRepository incubatorSuggestionRepository;
    private final ReviewService reviewService;

    @Transactional(readOnly = true)
    public SuggestionCountsResponse counts() {
        return new SuggestionCountsResponse(incubatorSuggestionRepository.count(),
                reviewService.countProcessedReviews());
    }

    @Transactional
    public int importSuggestions() {
        var suggestions = incubatorSuggestionRepository.findUnlinked();
        for (var suggestion : suggestions) {
            reviewService.createFromSuggestion(suggestion.getLemma(),
                    statusFromLegacySuggestion(suggestion.getId(), suggestion.getStatus()), suggestion);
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
            // Other outcomes carry no assignee or decisions, so they are reviewed again.
            default -> ReviewStatus.READY_FOR_REVIEW;
        };
    }
}
