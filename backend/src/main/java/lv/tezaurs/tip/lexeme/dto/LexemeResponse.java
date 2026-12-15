package lv.tezaurs.tip.lexeme.dto;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import lv.tezaurs.tip.lexeme.entity.Lexeme;

public record LexemeResponse(
        UUID id,
        String lemma,
        boolean primary,
        Integer roleId,
        Integer paradigmId,
        String stem1,
        String stem2,
        String stem3,
        List<String> pronunciations,
        Map<String, Object> flags) {

    public static LexemeResponse from(Lexeme lexeme) {
        return new LexemeResponse(lexeme.getId(), lexeme.getLemma(), lexeme.isPrimary(),
                lexeme.getRoleId(), lexeme.getParadigmId(), lexeme.getStem1(),
                lexeme.getStem2(), lexeme.getStem3(), lexeme.getPronunciations(),
                lexeme.getFlags());
    }
}
