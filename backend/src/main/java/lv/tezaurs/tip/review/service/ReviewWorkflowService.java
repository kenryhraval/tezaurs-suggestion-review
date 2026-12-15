package lv.tezaurs.tip.review.service;

import java.util.Arrays;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import lv.tezaurs.tip.review.entity.Review;
import lv.tezaurs.tip.review.entity.ReviewStatus;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class ReviewWorkflowService {
    private final ReviewAccessService reviewAccessService;

    public List<ReviewStatus> availableStatusActions(Review review, String username) {
        if (username == null) {
            return List.of();
        }

        ReviewStatus status = review.getStatus();
        return Arrays.stream(ReviewStatus.values())
                .filter(nextStatus -> canTransitionStatus(status, nextStatus)
                        && reviewAccessService.canChangeStatus(review, username))
                .toList();
    }

    boolean canTransitionStatus(ReviewStatus current, ReviewStatus target) {
        return transitions(current).contains(target);
    }

    private Set<ReviewStatus> transitions(ReviewStatus current) {
        return switch (current) {
            case NEW -> Set.of(ReviewStatus.READY_FOR_REVIEW, ReviewStatus.IN_PROGRESS, ReviewStatus.GARBAGE);
            case READY_FOR_REVIEW -> Set.of(ReviewStatus.IN_PROGRESS, ReviewStatus.GARBAGE);
            case IN_PROGRESS -> Set.of(ReviewStatus.INVENTED, ReviewStatus.ALREADY_EXISTS, ReviewStatus.INSUFFICIENT_DATA,
                    ReviewStatus.NEEDS_EXPERT, ReviewStatus.COMPLETED, ReviewStatus.READY_FOR_REVIEW, ReviewStatus.GARBAGE);
            case INVENTED, INSUFFICIENT_DATA, NEEDS_EXPERT, ALREADY_EXISTS -> Set.of(ReviewStatus.IN_PROGRESS);
            case GARBAGE -> Set.of(ReviewStatus.READY_FOR_REVIEW);
            case COMPLETED -> Set.of();
        };
    }
}
