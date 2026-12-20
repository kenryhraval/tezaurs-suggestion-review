package lv.tezaurs.tip.example.controller;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Max;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lv.tezaurs.tip.common.web.ProxyUsernameResolver;
import lv.tezaurs.tip.corpus.dto.Corpus;
import lv.tezaurs.tip.corpus.dto.CorpusSearchResponse;
import lv.tezaurs.tip.corpus.service.CorpusService;
import lv.tezaurs.tip.example.dto.ExampleResponse;
import lv.tezaurs.tip.example.dto.SavedExamplePage;
import lv.tezaurs.tip.example.dto.SavedExampleSourceCount;
import lv.tezaurs.tip.example.dto.UpdateExampleRequest;
import lv.tezaurs.tip.example.dto.SaveExampleRequest;
import lv.tezaurs.tip.corpus.dto.SelectCorpusExamplesRequest;
import lv.tezaurs.tip.example.entity.ExampleSource;
import lv.tezaurs.tip.example.service.ExampleService;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.ServletRequestBindingException;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/reviews/{reviewId}/examples")
@RequiredArgsConstructor
public class ExampleController {
    private final ExampleService exampleService;
    private final CorpusService corpusService;
    private final ProxyUsernameResolver proxyUsernameResolver;

    @GetMapping
    SavedExamplePage getExamplesPage(@PathVariable UUID reviewId,
            @RequestParam(required = false) ExampleSource source,
            @RequestParam(required = false) Corpus corpus,
            @RequestParam(defaultValue = "") @Size(max = 255) String query,
            @RequestParam(defaultValue = "false") boolean unassigned,
            @RequestParam(defaultValue = "false") boolean approvedOnly,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
        return exampleService.getExamplesPage(reviewId, source, corpus, query, unassigned, approvedOnly, page, size);
    }

    @GetMapping("/search")
    CorpusSearchResponse searchCorpus(@PathVariable UUID reviewId, @RequestParam Corpus corpus,
            @RequestParam @NotBlank @Size(max = 255) String query,
            @RequestParam(defaultValue = "1") @Min(1) int page,
            @RequestParam(defaultValue = "false") boolean exactOnly) {
        return corpusService.searchExamples(reviewId, query, corpus, page, exactOnly);
    }

    @GetMapping("/stats")
    List<SavedExampleSourceCount> getExampleCountsBySource(@PathVariable UUID reviewId,
            @RequestParam(defaultValue = "") @Size(max = 255) String query) {
        return exampleService.getExampleCountsBySource(reviewId, query);
    }

    @PostMapping
    ExampleResponse saveExample(
            @PathVariable UUID reviewId,
            @Valid @RequestBody SaveExampleRequest request,
            @RequestHeader(HttpHeaders.AUTHORIZATION) String authorization) {
        String username = proxyUsernameResolver.requireUsername(authorization);
        return exampleService.saveExamples(reviewId, List.of(request), username).getFirst();
    }

    @PutMapping("/{exampleId}")
    ExampleResponse updateExample(
            @PathVariable UUID reviewId,
            @PathVariable UUID exampleId,
            @Valid @RequestBody UpdateExampleRequest request,
            @RequestHeader(HttpHeaders.AUTHORIZATION) String authorization) {
        String username = proxyUsernameResolver.requireUsername(authorization);
        return exampleService.updateExample(reviewId, exampleId, request, username);
    }

    @DeleteMapping("/{exampleId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteExample(
            @PathVariable UUID reviewId,
            @PathVariable UUID exampleId,
            @RequestHeader(HttpHeaders.AUTHORIZATION) String authorization) {
        String username = proxyUsernameResolver.requireUsername(authorization);
        exampleService.deleteExample(reviewId, exampleId, username);
    }

    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteExamplesBySource(
            @PathVariable UUID reviewId,
            @RequestParam(required = false) Corpus corpus,
            @RequestParam(required = false) ExampleSource source,
            @RequestHeader(HttpHeaders.AUTHORIZATION) String authorization) throws ServletRequestBindingException {
        boolean corpusSelected = corpus != null && source == null;
        boolean externalSelected = corpus == null && source == ExampleSource.EXTERNAL;
        if (!corpusSelected && !externalSelected) {
            throw new ServletRequestBindingException("Norādiet korpusu vai ārēju avotu.");
        }

        String username = proxyUsernameResolver.requireUsername(authorization);
        exampleService.deleteUnapprovedExamplesBySource(reviewId, corpus, username);
    }

    @PostMapping("/select")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void selectCorpusExamples(
            @PathVariable UUID reviewId,
            @Valid @RequestBody SelectCorpusExamplesRequest request,
            @RequestHeader(HttpHeaders.AUTHORIZATION) String authorization) {
        String username = proxyUsernameResolver.requireUsername(authorization);
        corpusService.selectAndSaveCorpusExamples(reviewId, request, username);
    }
}
