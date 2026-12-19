package lv.tezaurs.tip.sense.dto;

import java.util.UUID;
import lombok.Builder;
import lv.tezaurs.tip.sense.entity.Sense;
import lv.tezaurs.tip.sense.entity.SenseOrigin;

@Builder
public record SenseResponse(
        UUID id,
        String gloss,
        String generatedDefinition,
        boolean approved,
        Integer existingSenseId,
        SenseOrigin origin,
        UUID parentSenseId,
        Integer orderNo,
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
                .origin(sense.getOrigin())
                .parentSenseId(sense.getParentSenseId())
                .orderNo(sense.getOrderNo())
                .modelReason(sense.getModelReason())
                .modelSenseType(sense.getModelSenseType())
                .modelConfidence(sense.getModelConfidence())
                .build();
    }
}
