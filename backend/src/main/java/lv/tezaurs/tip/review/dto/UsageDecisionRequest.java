package lv.tezaurs.tip.review.dto;

import jakarta.validation.constraints.NotNull;
import lv.tezaurs.tip.review.entity.UsageDecision;

public record UsageDecisionRequest(@NotNull UsageDecision decision) {
}
