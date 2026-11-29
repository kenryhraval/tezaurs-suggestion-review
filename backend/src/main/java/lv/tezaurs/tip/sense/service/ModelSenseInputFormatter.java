package lv.tezaurs.tip.sense.service;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.regex.Pattern;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import lv.tezaurs.tip.common.util.CorpusTextFormatter;
import lv.tezaurs.tip.example.entity.Example;
import lv.tezaurs.tip.model.dto.SenseRequestForModel.SenseContext;
import lv.tezaurs.tip.sense.entity.Sense;

@NoArgsConstructor(access = AccessLevel.PRIVATE)
final class ModelSenseInputFormatter {
    private static final String LETTER_OR_DIGIT = "[\\p{L}\\p{N}]";

    static String formatUsage(Example example, String lemma) {
        String markedCitation = markedUsage(example, lemma);
        return markedCitation == null ? CorpusTextFormatter.format(example.getCitation()) : markedCitation;
    }

    static String markedUsage(Example example, String lemma) {
        String citation = example.getCitation();
        String markedCitation = markStoredMatch(citation, example.getMatchStart(), example.getMatchEnd());
        if (markedCitation != null) {
            return markedCitation;
        }
        if (lemma.isBlank()) {
            return null;
        }

        String formattedCitation = formatUnmarkedText(citation);
        String wholeLemma = "(?<!" + LETTER_OR_DIGIT + ")" + Pattern.quote(lemma) + "(?!" + LETTER_OR_DIGIT + ")";
        var lemmaMatch = Pattern.compile(wholeLemma, Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE)
                .matcher(formattedCitation);
        if (!lemmaMatch.find()) {
            return null;
        }

        return formattedCitation.substring(0, lemmaMatch.start()) + "«" + lemmaMatch.group() + "»"
                + formattedCitation.substring(lemmaMatch.end());
    }

    private static String markStoredMatch(String citation, Integer matchStart, Integer matchEnd) {
        if (matchStart == null || matchEnd == null || matchStart < 0
                || matchStart >= matchEnd || matchEnd > citation.length()) {
            return null;
        }

        // Offsets refer to the original citation. Split it before cleaning markup and whitespace.
        String matchedText = formatUnmarkedText(citation.substring(matchStart, matchEnd)).trim();
        if (matchedText.isBlank()) {
            return null;
        }

        String leftContext = formatUnmarkedText(citation.substring(0, matchStart));
        String rightContext = formatUnmarkedText(citation.substring(matchEnd));
        return leftContext + "«" + matchedText + "»" + rightContext;
    }

    private static String formatUnmarkedText(String text) {
        // Reserve guillemets for the matched occurrence in model input.
        return CorpusTextFormatter.format(text).replace('«', '“').replace('»', '”');
    }

    static List<SenseContext> context(List<Sense> senses, List<Example> examples, String lemma) {
        // The model refers to parent senses by their 1-based position in the submitted list.
        Map<UUID, Integer> modelSenseNumbersById = new HashMap<>();
        for (int index = 0; index < senses.size(); index++) {
            modelSenseNumbersById.put(senses.get(index).getId(), index + 1);
        }

        return senses.stream()
                .map(sense -> {
                    List<String> markedExamples = examples.stream()
                            .filter(example -> example.getSense() != null
                                    && example.getSense().getId().equals(sense.getId()))
                            .map(example -> markedUsage(example, lemma))
                            .filter(Objects::nonNull)
                            .toList();

                    Integer parentSenseNumber = null;
                    if (sense.getParentSenseId() != null) {
                        parentSenseNumber = modelSenseNumbersById.get(sense.getParentSenseId());
                    }

                    return new SenseContext(sense.getGloss(), parentSenseNumber, markedExamples);
                })
                .toList();
    }
}
