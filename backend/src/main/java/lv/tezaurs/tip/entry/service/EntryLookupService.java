package lv.tezaurs.tip.entry.service;

import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lv.tezaurs.tip.common.error.NotFoundException;
import lv.tezaurs.tip.entry.entity.Entry;
import lv.tezaurs.tip.entry.repository.EntryRepository;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class EntryLookupService {
    private final EntryRepository entryRepository;

    public Entry requireDraftEntry(UUID reviewId) {
        return entryRepository.findByReviewId(reviewId)
                .orElseThrow(() -> new NotFoundException("Šķirkļa melnraksts netika atrasts."));
    }
}
