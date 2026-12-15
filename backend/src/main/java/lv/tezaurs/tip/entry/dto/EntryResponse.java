package lv.tezaurs.tip.entry.dto;

import java.util.List;
import java.util.Map;
import lv.tezaurs.tip.entry.entity.EntryType;
import java.util.UUID;
import lv.tezaurs.tip.entry.entity.Entry;
import lv.tezaurs.tip.lexeme.dto.LexemeResponse;

public record EntryResponse(
        UUID id,
        String heading,
        String humanKey,
        EntryType type,
        String etymology,
        String normativeComment,
        String scientificName,
        String source,
        String notes,
        Map<String, Object> flags,
        List<LexemeResponse> lexemes) {

    public static EntryResponse from(Entry entry, List<LexemeResponse> lexemes) {
        return new EntryResponse(entry.getId(), entry.getHeading(), entry.humanKey(),
                entry.getType(),
                entry.getEtymology(), entry.getNormativeComment(),
                entry.getScientificName(), entry.getSource(), entry.getNotes(),
                entry.getFlags(),
                lexemes);
    }
}
