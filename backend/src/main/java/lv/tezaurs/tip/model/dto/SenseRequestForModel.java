package lv.tezaurs.tip.model.dto;

import java.util.List;

public record SenseRequestForModel(String lemma, List<String> usages, List<SenseContext> senses) {
    public record SenseContext(String gloss, Integer parent, List<String> examples) {
    }
}
