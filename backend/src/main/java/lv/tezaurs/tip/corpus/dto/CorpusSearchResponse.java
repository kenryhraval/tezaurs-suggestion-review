package lv.tezaurs.tip.corpus.dto;

import java.util.List;
import java.util.UUID;

public record CorpusSearchResponse(
        Corpus corpus, String label, String query,
        int page, int pageSize, long total, String url, List<Example> examples) {
    public record Example(long tokenNumber, String left, String match, String right, String citation, String reference,
            String sourceLabel, String sourceUrl, Saved saved) {
        public Example withSaved(Saved saved) {
            return new Example(tokenNumber, left, match, right, citation, reference, sourceLabel, sourceUrl, saved);
        }
    }

    public record Saved(UUID id, boolean approved) {
    }
}
