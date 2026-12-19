package lv.tezaurs.tip.lexeme.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record SaveLexemeRequest(
        @NotBlank @Size(max = 255) String lemma,
        boolean primary,
        @NotNull Integer roleId,
        Integer paradigmId,
        @Size(max = 10000) String stem1,
        @Size(max = 10000) String stem2,
        @Size(max = 10000) String stem3) {
}
