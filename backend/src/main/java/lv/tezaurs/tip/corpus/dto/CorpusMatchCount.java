package lv.tezaurs.tip.corpus.dto;

public record CorpusMatchCount(Corpus id, String label, Long total, String error) {
}
