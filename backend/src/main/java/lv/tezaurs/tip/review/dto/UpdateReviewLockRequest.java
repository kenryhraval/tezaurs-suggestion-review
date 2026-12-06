package lv.tezaurs.tip.review.dto;

import jakarta.validation.constraints.NotNull;

public record UpdateReviewLockRequest(@NotNull Boolean locked) {
}
