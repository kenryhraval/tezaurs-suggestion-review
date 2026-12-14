package lv.tezaurs.tip.sense.service;

import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lv.tezaurs.tip.common.error.NotFoundException;
import lv.tezaurs.tip.sense.entity.Sense;
import lv.tezaurs.tip.sense.repository.SenseRepository;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class SenseLookupService {
    private final SenseRepository senseRepository;

    public Sense requireSenseInReview(UUID reviewId, UUID senseId) {
        return senseRepository.findByIdAndReviewId(senseId, reviewId)
                .orElseThrow(() -> new NotFoundException("Nozīme šajā perēklī netika atrasta."));
    }
}
