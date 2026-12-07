package lv.tezaurs.tip.example.dto;

import java.util.Map;
import java.util.UUID;

public record SavedExampleCounts(
        long total,
        long unassigned,
        Map<UUID, Long> bySense,
        Map<UUID, Long> approvedBySense) {
}
