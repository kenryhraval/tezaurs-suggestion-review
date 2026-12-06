package lv.tezaurs.tip.sense.controller;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lv.tezaurs.tip.example.dto.SavedExampleCounts;
import lv.tezaurs.tip.example.dto.SavedExamplePage;
import lv.tezaurs.tip.example.service.ExampleService;
import lv.tezaurs.tip.sense.dto.MergeSenseRequest;
import lv.tezaurs.tip.sense.dto.SaveSenseRequest;
import lv.tezaurs.tip.sense.dto.SenseResponse;
import lv.tezaurs.tip.sense.service.SenseService;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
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
@RequestMapping("/api/reviews/{reviewId}/senses")
@RequiredArgsConstructor
public class SenseController {
    private final SenseService service;
    private final ExampleService exampleService;

    @GetMapping
    List<SenseResponse> findAll(@PathVariable UUID reviewId) {
        return service.findAllForReview(reviewId);
    }

    @GetMapping("/examples/stats")
    SavedExampleCounts getExampleCountsBySense(@PathVariable UUID reviewId) {
        return exampleService.getExampleCountsBySense(reviewId);
    }

    @GetMapping("/{senseId}/examples")
    SavedExamplePage getSenseExamplesPage(@PathVariable UUID reviewId, @PathVariable UUID senseId,
            @RequestParam(defaultValue = "false") boolean approvedOnly,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
        return exampleService.getSenseExamplesPage(reviewId, senseId, approvedOnly, page, size);
    }

    @PostMapping
    SenseResponse create(
            @PathVariable UUID reviewId,
            @Valid @RequestBody SaveSenseRequest request,
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization) {
        return service.create(reviewId, request, authorization);
    }

    @PutMapping("/{senseId}")
    SenseResponse update(
            @PathVariable UUID reviewId,
            @PathVariable UUID senseId,
            @Valid @RequestBody SaveSenseRequest request,
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization) {
        return service.update(reviewId, senseId, request, authorization);
    }

    @PostMapping("/{senseId}/merge")
    SenseResponse merge(
            @PathVariable UUID reviewId,
            @PathVariable UUID senseId,
            @Valid @RequestBody MergeSenseRequest request,
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization) {
        return service.merge(reviewId, senseId, request.targetSenseId(), authorization);
    }

    @DeleteMapping("/{senseId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(
            @PathVariable UUID reviewId,
            @PathVariable UUID senseId,
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization) {
        service.delete(reviewId, senseId, authorization);
    }

}
