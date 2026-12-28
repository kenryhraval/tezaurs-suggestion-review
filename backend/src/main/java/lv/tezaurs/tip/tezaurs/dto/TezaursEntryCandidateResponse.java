package lv.tezaurs.tip.tezaurs.dto;

import java.nio.charset.StandardCharsets;
import java.util.List;
import lv.tezaurs.tip.tezaurs.entity.TezaursEntry;
import org.springframework.web.util.UriUtils;

public record TezaursEntryCandidateResponse(
        Integer id, String heading, String humanKey, String url, List<TezaursSenseResponse> senses) {

    // Entries on tezaurs.lv are addressed by their human key, e.g. https://tezaurs.lv/lemt:1
    private static final String TEZAURS_URL = "https://tezaurs.lv/";

    public static TezaursEntryCandidateResponse from(TezaursEntry entry) {
        return new TezaursEntryCandidateResponse(entry.getId(), entry.getHeading(), entry.getHumanKey(),
                TEZAURS_URL + UriUtils.encodePathSegment(entry.getHumanKey(), StandardCharsets.UTF_8),
                entry.getSenses().stream().map(TezaursSenseResponse::from).toList());
    }
}
