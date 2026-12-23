package lv.tezaurs.tip.tezaurs.dto;

import java.util.List;
import lv.tezaurs.tip.tezaurs.entity.TezaursEntry;

public record TezaursEntryCandidateResponse(
        Integer id, String heading, String humanKey, List<TezaursSenseResponse> senses) {

    public static TezaursEntryCandidateResponse from(TezaursEntry entry) {
        return new TezaursEntryCandidateResponse(entry.getId(), entry.getHeading(), entry.getHumanKey(),
                entry.getSenses().stream().map(TezaursSenseResponse::from).toList());
    }
}
