package lv.tezaurs.tip.model.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.util.List;

@JsonIgnoreProperties(ignoreUnknown = true)
public record ClusteringResponseFromModel(List<SenseCluster> senses, List<NoiseCluster> noise) {
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record SenseCluster(String id, String kind, String definition, List<Integer> usages, String why, String type,
            Double confidence) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record NoiseCluster(String id, String meaning, List<Integer> usages) {
    }
}
