package lv.tezaurs.tip.review.dto;

import com.fasterxml.jackson.annotation.JsonAnySetter;
import jakarta.validation.constraints.NotNull;
import lv.tezaurs.tip.review.entity.ReviewType;

public record UpdateReviewTypeRequest(@NotNull ReviewType type, Integer matchedEntryId) {

    @JsonAnySetter
    public void rejectUnknownField(String field, Object value) {
        throw new IllegalArgumentException("Unexpected review type field: " + field);
    }
}
