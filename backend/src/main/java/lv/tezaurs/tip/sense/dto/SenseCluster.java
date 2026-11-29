package lv.tezaurs.tip.sense.dto;

import java.util.List;
import java.util.UUID;

public record SenseCluster(String description, UUID senseId, List<UUID> exampleIds, String reason, String senseType,
        Double confidence) {
    public SenseCluster(String description, UUID senseId, List<UUID> exampleIds) {
        this(description, senseId, exampleIds, null, null, null);
    }
}
