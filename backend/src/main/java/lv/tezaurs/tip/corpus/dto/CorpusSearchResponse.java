package lv.tezaurs.tip.corpus.dto;

import java.util.List;
import java.util.UUID;

public record CorpusSearchResponse(
        Corpus corpus,
        String label,
        String query,
        int page,
        int pageSize,
        long total,
        List<CorpusExample> examples) {

    public record CorpusExample(
            long tokenNumber,
            String left,
            String match,
            String right,
            String citation,
            String reference,
            String sourceLabel,
            String sourceUrl,
            String corpusExampleUrl,
            SavedExample saved) {

        public CorpusExample withSavedExample(SavedExample savedExample) {
            return new CorpusExample(tokenNumber, left, match, right, citation, reference, sourceLabel, sourceUrl,
                    corpusExampleUrl, savedExample);
        }
    }

    public record SavedExample(UUID id, boolean approved, UUID senseId) {
    }
}
