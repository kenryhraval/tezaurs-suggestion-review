package lv.tezaurs.tip.sense.dto;

import jakarta.validation.constraints.Size;

public record GenerateDefinitionRequest(@Size(max = 100) String modelId) {
}
