package lv.tezaurs.tip.sense.dto;

import java.util.List;
import java.util.UUID;

public record UnassignedExamples(String code, String reason, List<UUID> exampleIds) {
}
