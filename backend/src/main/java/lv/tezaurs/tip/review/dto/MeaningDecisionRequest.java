package lv.tezaurs.tip.review.dto;

import jakarta.validation.constraints.NotNull;

public record MeaningDecisionRequest(@NotNull Integer matchedEntryId, @NotNull Boolean meaningAlreadyExists) {
}
