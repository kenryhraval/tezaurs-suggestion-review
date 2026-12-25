package lv.tezaurs.tip.review.entity;

import static lv.tezaurs.tip.review.entity.ReviewStage.CHECKING_TEZAURS;
import static lv.tezaurs.tip.review.entity.ReviewStage.CHECKING_USAGE;
import static lv.tezaurs.tip.review.entity.ReviewStage.DRAFTING;
import static lv.tezaurs.tip.review.entity.ReviewStatus.ALREADY_EXISTS;
import static lv.tezaurs.tip.review.entity.ReviewStatus.GARBAGE;
import static lv.tezaurs.tip.review.entity.ReviewStatus.INSUFFICIENT_DATA;
import static lv.tezaurs.tip.review.entity.ReviewStatus.INVENTED;
import static lv.tezaurs.tip.review.entity.ReviewStatus.IN_PROGRESS;
import static lv.tezaurs.tip.review.entity.ReviewStatus.NEEDS_EXPERT;
import static lv.tezaurs.tip.review.entity.ReviewStatus.NEW;
import static lv.tezaurs.tip.review.entity.ReviewStatus.READY_FOR_REVIEW;

import java.util.Set;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * Actions on a review and where they are available: in which statuses, who may perform them
 * while the review is IN_PROGRESS, and in which stages. Outside IN_PROGRESS there is no assignee
 * or stage, so any signed-in user may perform them.
 */
@Getter
@RequiredArgsConstructor
public enum ReviewAction {
    // Status changes
    TAKE(Set.of(NEW, READY_FOR_REVIEW, INVENTED, INSUFFICIENT_DATA, NEEDS_EXPERT, ALREADY_EXISTS),
            Actor.EDITOR, Set.of(CHECKING_TEZAURS, CHECKING_USAGE, DRAFTING)),
    RELEASE(Set.of(IN_PROGRESS), Actor.ASSIGNEE, Set.of(CHECKING_TEZAURS, CHECKING_USAGE, DRAFTING)),
    MARK_READY(Set.of(NEW, GARBAGE), Actor.EDITOR, Set.of(CHECKING_TEZAURS, CHECKING_USAGE, DRAFTING)),
    DISCARD(Set.of(NEW, READY_FOR_REVIEW, IN_PROGRESS),
            Actor.ASSIGNEE, Set.of(CHECKING_TEZAURS, CHECKING_USAGE, DRAFTING)),
    COMPLETE(Set.of(IN_PROGRESS), Actor.ASSIGNEE, Set.of(DRAFTING)),

    // Other actions
    MERGE(Set.of(NEW, READY_FOR_REVIEW, GARBAGE, IN_PROGRESS,
                    INVENTED, ALREADY_EXISTS, INSUFFICIENT_DATA, NEEDS_EXPERT),
            Actor.EDITOR, Set.of(CHECKING_TEZAURS, CHECKING_USAGE, DRAFTING)),
    DETACH_SUGGESTION(Set.of(NEW, READY_FOR_REVIEW, GARBAGE, IN_PROGRESS),
            Actor.ASSIGNEE, Set.of(CHECKING_TEZAURS, CHECKING_USAGE, DRAFTING)),
    RENAME(Set.of(IN_PROGRESS), Actor.EDITOR, Set.of(CHECKING_TEZAURS, CHECKING_USAGE, DRAFTING)),
    CHANGE_LOCK(Set.of(IN_PROGRESS), Actor.ASSIGNEE, Set.of(CHECKING_TEZAURS, CHECKING_USAGE, DRAFTING)),
    DECIDE_DICTIONARY(Set.of(IN_PROGRESS), Actor.ASSIGNEE, Set.of(CHECKING_TEZAURS, CHECKING_USAGE, DRAFTING)),
    DECIDE_USAGE(Set.of(IN_PROGRESS), Actor.ASSIGNEE, Set.of(CHECKING_USAGE, DRAFTING)),
    EDIT_EXAMPLES(Set.of(IN_PROGRESS), Actor.EDITOR, Set.of(CHECKING_USAGE, DRAFTING)),
    EDIT_DRAFT(Set.of(IN_PROGRESS), Actor.EDITOR, Set.of(DRAFTING));

    /** Who may perform the action while the review is IN_PROGRESS. */
    public enum Actor {
        /** Any signed-in user, unless the assignee has locked the review. */
        EDITOR,
        /** Only the assignee. */
        ASSIGNEE
    }

    private final Set<ReviewStatus> statuses;
    private final Actor actor;
    private final Set<ReviewStage> stages;
}
