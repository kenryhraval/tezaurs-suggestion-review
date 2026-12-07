package lv.tezaurs.tip.review.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lv.tezaurs.tip.review.entity.ReviewStatus;

public record UpdateStatusRequest(@NotNull ReviewStatus status, @Size(max = 10000) String completionNote) {
    public UpdateStatusRequest(ReviewStatus status) {
        this(status, null);
    }
}
