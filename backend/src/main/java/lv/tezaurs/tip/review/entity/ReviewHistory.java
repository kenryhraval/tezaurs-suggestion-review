package lv.tezaurs.tip.review.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lv.tezaurs.tip.suggestion.entity.IncubatorSuggestion;
import org.hibernate.annotations.CreationTimestamp;

@Entity
@Table(name = "review_history", schema = "review")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ReviewHistory {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private UUID reviewId;

    @Column(nullable = false)
    private String changedBy;

    @CreationTimestamp
    @Column(nullable = false)
    private Instant changedAt;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private ReviewStatus previousStatus;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private ReviewStatus newStatus;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private ReviewStage previousStage;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private ReviewStage newStage;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private ReviewType previousType;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private ReviewType newType;

    private String previousAssignee;
    private String newAssignee;

    private Integer mergedSuggestionId;

    @Column(columnDefinition = "text")
    private String mergedSuggestionTerm;

    private Instant mergedSuggestionSubmittedAt;

    public ReviewHistory(UUID reviewId, String changedBy, ReviewWorkflowState previous, ReviewWorkflowState current) {
        this.reviewId = reviewId;
        this.changedBy = changedBy;
        this.previousStatus = previous.status();
        this.newStatus = current.status();
        this.previousStage = previous.stage();
        this.newStage = current.stage();
        this.previousType = previous.type();
        this.newType = current.type();
        this.previousAssignee = previous.assignee();
        this.newAssignee = current.assignee();
    }

    public static ReviewHistory fromMerge(Review target, IncubatorSuggestion suggestion, String changedBy) {
        ReviewWorkflowState state = ReviewWorkflowState.from(target);
        ReviewHistory history = new ReviewHistory(target.getId(), changedBy, state, state);
        history.mergedSuggestionId = suggestion.getId();
        history.mergedSuggestionTerm = suggestion.getLemma();
        history.mergedSuggestionSubmittedAt = suggestion.getCreatedAt();
        return history;
    }
}
