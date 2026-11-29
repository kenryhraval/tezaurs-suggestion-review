package lv.tezaurs.tip.model.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

@JsonIgnoreProperties(ignoreUnknown = true)
public record DefinitionResponseFromModel(String definition) {
}
