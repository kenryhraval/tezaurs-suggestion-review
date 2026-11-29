package lv.tezaurs.tip.common.util;

import java.util.regex.Pattern;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.springframework.web.util.HtmlUtils;

@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class CorpusTextFormatter {
    // Match corpus markup while preserving literal text such as "<vārds>".
    // "Pirmais.<p id="42">&nbsp;Otrais.</p> Trešais." becomes "Pirmais. Otrais. Trešais."
    private static final Pattern CORPUS_TAG = Pattern.compile("""
            </?              # Start of <p> or </p>
            (?:p|s|doc|g)    # Paragraph, sentence, document, or glue
            (?:\\s[^>]*)?    # Attributes can be absent, as in <doc>, or present, as in <doc id="42">
            \\s*/?>          # End of tag, including self-closing forms such as <g/>
            """, Pattern.CASE_INSENSITIVE | Pattern.COMMENTS);
    private static final char NON_BREAKING_SPACE = '\u00a0';
    private static final Pattern WHITESPACE = Pattern.compile("\\s+");

    public static String format(String text) {
        String decodedText = HtmlUtils.htmlUnescape(text);
        String textWithoutCorpusTags = CORPUS_TAG.matcher(decodedText).replaceAll(" ");
        String normalizedSpaces = textWithoutCorpusTags.replace(NON_BREAKING_SPACE, ' ');

        return WHITESPACE.matcher(normalizedSpaces).replaceAll(" ");
    }
}
