package lv.tezaurs.tip.review.entity;

public record ReviewWorkflowState(ReviewStatus status, ReviewStage stage, ReviewType type, String assignee) {
    public static ReviewWorkflowState from(Review review) {
        return new ReviewWorkflowState(review.getStatus(), review.getStage(), review.getType(), review.getAssignee());
    }
}
