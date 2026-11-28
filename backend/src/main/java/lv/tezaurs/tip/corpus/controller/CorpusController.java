package lv.tezaurs.tip.corpus.controller;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lv.tezaurs.tip.corpus.dto.CorpusMatchCount;
import lv.tezaurs.tip.corpus.service.CorpusService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/corpora")
@RequiredArgsConstructor
public class CorpusController {
    private final CorpusService corpusService;

    @GetMapping
    List<CorpusMatchCount> counts(@RequestParam @NotBlank @Size(max = 255) String query,
            @RequestParam(defaultValue = "false") boolean exactOnly) {
        return corpusService.countMatchesInAllCorpora(query, exactOnly);
    }
}
