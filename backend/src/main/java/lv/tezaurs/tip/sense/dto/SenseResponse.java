package lv.tezaurs.tip.sense.dto;

import java.util.Map;
import java.util.UUID;
import lombok.Builder;
import lv.tezaurs.tip.sense.entity.Sense;

@Builder
public record SenseResponse(
        UUID id,
        String gloss,
        String generatedDefinition,
        boolean approved,
        Integer existingSenseId,
        UUID parentSenseId,
        int orderNo,
        Map<String, Object> flags,
        String modelReason,
        String modelSenseType,
        Double modelConfidence) {

    public static SenseResponse from(Sense sense) {
        return SenseResponse.builder()
                .id(sense.getId())
                .gloss(sense.getGloss())
                .generatedDefinition(sense.getGeneratedDefinition())
                .approved(sense.isApproved())
                .existingSenseId(sense.getExistingSenseId())
                .parentSenseId(sense.getParentSenseId())
                .orderNo(sense.getOrderNo())
                .flags(sense.getFlags())
                .modelReason(sense.getModelReason())
                .modelSenseType(sense.getModelSenseType())
                .modelConfidence(sense.getModelConfidence())
                .build();
    }
}
