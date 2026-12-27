package lv.tezaurs.tip.corpus.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public record SelectCorpusExamplesRequest(
        @NotNull Corpus corpus,
        @NotBlank @Size(max = 255) String query,
        boolean exactOnly,
        @NotNull @Positive Integer count) {
}
