package lv.tezaurs.tip.review.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

import lv.tezaurs.tip.common.error.ConflictException;
import lv.tezaurs.tip.review.entity.Review;
import lv.tezaurs.tip.review.entity.ReviewAction;
import lv.tezaurs.tip.review.entity.ReviewStage;
import lv.tezaurs.tip.review.entity.ReviewStatus;
import lv.tezaurs.tip.review.repository.ReviewRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class ReviewAccessServiceTest {
    private static final String ASSIGNEE = "anna";

    private final ReviewAccessService access = new ReviewAccessService(mock(ReviewRepository.class));

    // The perēklis is assigned to "anna". Each refused row differs from an allowed row in one column.
    // RENAME may be done by any editor, DECIDE_DICTIONARY only by the assignee, EDIT_DRAFT only while drafting.
    @ParameterizedTest
    @CsvSource(delimiter = '|', nullValues = "null", textBlock = """
            # action          | status           | stage            | locked | user  | allowed
            RENAME            | IN_PROGRESS      | CHECKING_TEZAURS | false  | null  | false
            RENAME            | IN_PROGRESS      | CHECKING_TEZAURS | false  | juris | true
            RENAME            | COMPLETED        | null             | false  | anna  | false
            TAKE              | READY_FOR_REVIEW | null             | false  | juris | true
            TAKE              | IN_PROGRESS      | CHECKING_TEZAURS | false  | juris | false
            DECIDE_DICTIONARY | IN_PROGRESS      | CHECKING_TEZAURS | false  | anna  | true
            DECIDE_DICTIONARY | IN_PROGRESS      | CHECKING_TEZAURS | false  | juris | false
            RENAME            | IN_PROGRESS      | CHECKING_TEZAURS | true   | juris | false
            RENAME            | IN_PROGRESS      | CHECKING_TEZAURS | true   | anna  | true
            EDIT_DRAFT        | IN_PROGRESS      | DRAFTING         | false  | anna  | true
            EDIT_DRAFT        | IN_PROGRESS      | CHECKING_USAGE   | false  | anna  | false
            """)
    void allowsActionsByStatusUserLockAndStage(ReviewAction action, ReviewStatus status, ReviewStage stage,
                                              boolean locked, String user, boolean allowed) {
        Review review = new Review("vārds", status, "review01");
        review.setAssignee(ASSIGNEE);
        review.setStage(stage);
        review.setEditingLocked(locked);

        assertThat(access.isAllowed(review, user, action)).isEqualTo(allowed);
    }

    @Test
    void refusedActionsThrowAConflict() {
        Review review = new Review("vārds", ReviewStatus.COMPLETED, "review01");

        assertThatThrownBy(() -> access.require(review, ASSIGNEE, ReviewAction.RENAME))
                .isInstanceOf(ConflictException.class);
    }
}
