package lv.tezaurs.tip.sense.dto;

import jakarta.validation.constraints.NotNull;
import java.util.UUID;

public record MoveSenseRequest(@NotNull UUID adjacentSenseId) {
}
