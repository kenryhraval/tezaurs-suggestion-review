package lv.tezaurs.tip.model.dto;

import java.util.List;

public record DefinitionRequestForModel(String term, Sense sense, List<Sense> otherSenses) {
    public record Sense(String description, List<String> examples) {
    }
}
