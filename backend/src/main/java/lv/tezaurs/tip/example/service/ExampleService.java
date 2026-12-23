package lv.tezaurs.tip.example.service;

import java.net.URI;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lv.tezaurs.tip.common.error.ConflictException;
import lv.tezaurs.tip.common.error.NotFoundException;
import lv.tezaurs.tip.corpus.dto.Corpus;
import lv.tezaurs.tip.corpus.dto.CorpusSearchResponse;
import lv.tezaurs.tip.example.dto.ExampleResponse;
import lv.tezaurs.tip.example.dto.SaveExampleRequest;
import lv.tezaurs.tip.example.dto.SavedExampleCounts;
import lv.tezaurs.tip.example.dto.SavedExamplePage;
import lv.tezaurs.tip.example.dto.SavedExampleSourceCount;
import lv.tezaurs.tip.example.dto.UpdateExampleRequest;
import lv.tezaurs.tip.example.entity.Example;
import lv.tezaurs.tip.example.entity.ExampleSource;
import lv.tezaurs.tip.example.repository.ExampleRepository;
import lv.tezaurs.tip.review.entity.Review;
import lv.tezaurs.tip.review.service.ReviewAccessService;
import lv.tezaurs.tip.sense.entity.Sense;
import lv.tezaurs.tip.sense.service.SenseLookupService;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class ExampleService {
    private static final int MAX_EXAMPLES_PER_REVIEW = 5_000;

    private final ExampleRepository exampleRepository;
    private final SenseLookupService senseLookupService;
    private final ReviewAccessService reviewAccessService;

    @Transactional(readOnly = true)
    public SavedExamplePage getExamplesPage(UUID reviewId, ExampleSource source, Corpus corpus, String query,
            boolean unassigned, boolean approvedOnly, int requestedPage, int pageSize) {
        reviewAccessService.getReview(reviewId);

        return findExamplesPage(reviewId, source, corpus, query.strip(), null, unassigned, approvedOnly,
                requestedPage, pageSize);
    }

    @Transactional(readOnly = true)
    public SavedExamplePage getSenseExamplesPage(UUID reviewId, UUID senseId, boolean approvedOnly,
            int requestedPage, int pageSize) {
        reviewAccessService.getReview(reviewId);
        return findExamplesPage(reviewId, null, null, "", senseId, false, approvedOnly, requestedPage, pageSize);
    }

    private SavedExamplePage findExamplesPage(UUID reviewId, ExampleSource source, Corpus corpus, String query,
            UUID senseId, boolean unassigned, boolean approvedOnly, int requestedPage, int pageSize) {

        var countsByApproval = exampleRepository.countSavedExamplesByApproval(
                reviewId, source, corpus, query, senseId, unassigned);
        long totalExampleCount = countsByApproval.stream().mapToLong(ExampleRepository.ApprovalCount::getTotal).sum();
        long approvedExampleCount = countsByApproval.stream()
                .filter(ExampleRepository.ApprovalCount::getApproved)
                .mapToLong(ExampleRepository.ApprovalCount::getTotal).sum();

        long matchingExampleCount = approvedOnly ? approvedExampleCount : totalExampleCount;
        int totalPages = Math.toIntExact(Math.ceilDiv(matchingExampleCount, pageSize));
        int lastPage = Math.max(0, totalPages - 1);
        int returnedPage = Math.min(requestedPage, lastPage);

        List<ExampleResponse> examples = totalPages == 0 ? List.of()
                : exampleRepository.findSavedExamplePage(reviewId, source, corpus,
                        query, senseId, unassigned, approvedOnly, PageRequest.of(returnedPage, pageSize))
                        .stream().map(ExampleResponse::from).toList();

        return new SavedExamplePage(examples, returnedPage, totalPages, matchingExampleCount, approvedExampleCount);
    }

    @Transactional(readOnly = true)
    public Map<Long, CorpusSearchResponse.SavedExample> findSavedCorpusExamples(UUID reviewId, Corpus corpus,
            List<Long> tokenNumbers) {
        reviewAccessService.getReview(reviewId);
        if (tokenNumbers.isEmpty()) return Map.of();
        return exampleRepository.findSavedCorpusExamples(reviewId, corpus, tokenNumbers)
                .stream().collect(Collectors.toMap(Example::getTokenNumber,
                        example -> new CorpusSearchResponse.SavedExample(example.getId(), example.isApproved(),
                                example.getSense() == null ? null : example.getSense().getId())));
    }

    @Transactional(readOnly = true)
    public SavedExampleCounts getExampleCountsBySense(UUID reviewId) {
        reviewAccessService.getReview(reviewId);

        var exampleCounts = exampleRepository.countSavedExamplesBySense(reviewId);
        var countsBySense = new HashMap<UUID, Long>();
        var approvedBySense = new HashMap<UUID, Long>();
        long totalExampleCount = 0;
        long unassignedExampleCount = 0;

        for (var senseCount : exampleCounts) {
            UUID senseId = senseCount.getSenseId();
            long exampleCount = senseCount.getTotal();
            long approvedCount = senseCount.getApproved();

            totalExampleCount += exampleCount;
            if (senseId == null) {
                unassignedExampleCount = exampleCount;
            } else {
                countsBySense.put(senseId, exampleCount);
                approvedBySense.put(senseId, approvedCount);
            }
        }

        return new SavedExampleCounts(totalExampleCount, unassignedExampleCount, countsBySense, approvedBySense);
    }

    @Transactional(readOnly = true)
    public List<SavedExampleSourceCount> getExampleCountsBySource(UUID reviewId, String query) {
        reviewAccessService.getReview(reviewId);

        var countsBySource = exampleRepository.countSavedExamplesBySource(
                reviewId, query.strip());

        return countsBySource.stream()
                .map(sourceCount -> {
                    Corpus corpus = sourceCount.getCorpus();
                    if (corpus == null) {
                        return new SavedExampleSourceCount(null, "Citi avoti", sourceCount.getTotal());
                    }
                    return new SavedExampleSourceCount(corpus.name(), corpus.label, sourceCount.getTotal());
                }).toList();
    }

    @Transactional
    public List<ExampleResponse> saveExamples(UUID reviewId, List<SaveExampleRequest> requests, String username) {

        // Lock the review; requires status IN_PROGRESS, stage CHECKING_USAGE or DRAFTING, a known type and an edit lock that allows the user.
        Review review = reviewAccessService.getAndLockReview(reviewId);
        reviewAccessService.requireCanCollectExamples(review, username);

        long savedExampleCount = exampleRepository.countByReviewId(reviewId);
        List<ExampleResponse> savedExamples = new ArrayList<>(requests.size());

        for (SaveExampleRequest request : requests) {
            validateExample(request);
            Optional<Example> existingExample = findExistingCorpusExample(reviewId, request);
            if (existingExample.isPresent()) {
                savedExamples.add(ExampleResponse.from(existingExample.get()));
                continue;
            }

            if (savedExampleCount >= MAX_EXAMPLES_PER_REVIEW) {
                throw new ConflictException("Perēklim var pievienot līdz " + MAX_EXAMPLES_PER_REVIEW + " piemēriem.");
            }

            Example savedExample = exampleRepository.save(createExample(reviewId, request));
            savedExamples.add(ExampleResponse.from(savedExample));
            savedExampleCount++;
        }

        return savedExamples;
    }

    @Transactional
    public void deleteExample(UUID reviewId, UUID exampleId, String username) {
        // Lock the review; requires status IN_PROGRESS, stage CHECKING_USAGE or DRAFTING, a known type and an edit lock that allows the user.
        Review review = reviewAccessService.getAndLockReview(reviewId);
        reviewAccessService.requireCanCollectExamples(review, username);

        Example example = exampleRepository.findByIdAndReviewId(exampleId, reviewId)
                .orElseThrow(() -> new NotFoundException("Piemērs šajā perēklī netika atrasts."));

        if (example.isApproved()) {
            throw new ConflictException("Pirms piemēra dzēšanas atceliet tā apstiprinājumu.");
        }
        exampleRepository.delete(example);
    }

    @Transactional
    public void deleteUnapprovedExamplesBySource(UUID reviewId, Corpus corpus, String username) {
        // Lock the review; requires status IN_PROGRESS, stage CHECKING_USAGE or DRAFTING, a known type and an edit lock that allows the user.
        Review review = reviewAccessService.getAndLockReview(reviewId);
        reviewAccessService.requireCanCollectExamples(review, username);

        ExampleSource source = corpus == null ? ExampleSource.EXTERNAL : ExampleSource.CORPUS;

        exampleRepository.deleteUnapprovedBySource(reviewId, source, corpus);
    }

    @Transactional
    public ExampleResponse updateExample(UUID reviewId, UUID exampleId, UpdateExampleRequest request, String username) {
        // Lock the review; requires status IN_PROGRESS, stage CHECKING_USAGE or DRAFTING, a known type and an edit lock that allows the user.
        Review review = reviewAccessService.getAndLockReview(reviewId);
        reviewAccessService.requireCanCollectExamples(review, username);

        Example example = exampleRepository.findByIdAndReviewId(exampleId, reviewId)
                .orElseThrow(() -> new NotFoundException("Piemērs šajā perēklī netika atrasts."));
        UUID senseId = request.senseId();
        Sense target = null;
        if (senseId != null) {
            target = senseLookupService.requireSenseInReview(reviewId, senseId);
        }

        if (request.approved() && target == null) {
            throw new ConflictException("Pirms piemēra apstiprināšanas piesaistiet to nozīmei.");
        }

        assignToSense(example, target);
        example.setApproved(request.approved());
        return ExampleResponse.from(example);
    }

    public static Example createExample(UUID reviewId, SaveExampleRequest request) {
        // No access check: the calling service has already locked and checked the review.
        return Example.builder()
                .id(UUID.randomUUID())
                .reviewId(reviewId)
                .source(request.source())
                .corpus(request.corpus())
                .tokenNumber(request.tokenNumber())
                .query(request.query().trim())
                .citation(request.citation().trim())
                .matchStart(request.matchStart())
                .matchEnd(request.matchEnd())
                .url(request.source() == ExampleSource.EXTERNAL ? request.url().trim() : null)
                .reference(request.reference())
                .createdAt(Instant.now())
                .build();
    }

    public static void assignToSense(Example example, Sense target) {
        // No access check: the calling service has already locked and checked the review.
        if (target != null && !example.getReviewId().equals(target.getReviewId())) {
            throw new ConflictException("Piemēram un nozīmei jāpieder vienam perēklim.");
        }

        example.setModelNoise(null, null);
        Sense previous = example.getSense();
        if (previous == target) {
            return;
        }

        if (previous != null) {
            previous.getExamples().remove(example);
        }
        example.setSense(target);
        example.setApproved(false);
        if (target != null && !target.getExamples().contains(example)) {
            target.getExamples().add(example);
        }
    }

    public List<Example> findForReview(UUID reviewId) {
        return exampleRepository.findForReview(reviewId);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void deleteExamplesForReview(UUID reviewId) {
        // No access check: the calling service has already locked and checked the review.
        exampleRepository.deleteForReview(reviewId);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void moveSenseExamplesToReview(UUID senseId, UUID targetReviewId) {
        // No access check: the calling service has already locked and checked the review.
        exampleRepository.moveSenseExamplesToReview(senseId, targetReviewId);
    }

    @Transactional(readOnly = true)
    public long countRemainingExampleSlots(UUID reviewId) {
        return Math.max(0, MAX_EXAMPLES_PER_REVIEW - exampleRepository.countByReviewId(reviewId));
    }

    @Transactional(readOnly = true)
    public Set<Long> findSelectedTokenNumbersByReviewAndCorpus(UUID reviewId, Corpus corpus) {
        return new HashSet<>(exampleRepository.findSelectedTokenNumbersByReviewAndCorpus(reviewId, corpus));
    }

    private void validateExample(SaveExampleRequest request) {
        if (request.source() == ExampleSource.CORPUS && (request.corpus() == null || request.tokenNumber() == null)) {
            throw new ConflictException("Korpusa piemēram jānorāda korpuss un piemēra atrašanās vieta tajā.");
        }
        if (request.source() != ExampleSource.CORPUS && (request.corpus() != null || request.tokenNumber() != null)) {
            throw new ConflictException("Korpusu un piemēra atrašanās vietu tajā var norādīt tikai korpusa piemēriem.");
        }

        if (request.matchStart() != null || request.matchEnd() != null) {
            if (request.matchStart() == null || request.matchEnd() == null
                    || request.matchStart() < 0 || request.matchEnd() <= request.matchStart()
                    || request.matchEnd() > request.citation().trim().length()) {
                throw new ConflictException("Piemēra izcēluma robežas nav derīgas.");
            }
        }

        if (request.source() == ExampleSource.EXTERNAL) {
            validateUrl(request.url());
        }
    }

    private Optional<Example> findExistingCorpusExample(UUID reviewId, SaveExampleRequest request) {
        if (request.source() != ExampleSource.CORPUS) {
            return Optional.empty();
        }

        return exampleRepository.findByReviewIdAndCorpusAndTokenNumber(reviewId, request.corpus(), request.tokenNumber());
    }

    private static void validateUrl(String url) {
        try {
            URI uri = URI.create(url == null ? "" : url.trim());
            if (("http".equalsIgnoreCase(uri.getScheme()) || "https".equalsIgnoreCase(uri.getScheme()))
                    && uri.getHost() != null) return;
        } catch (IllegalArgumentException ignored) {
        }
        throw new ConflictException("Norādiet piemēra avota saiti, kas sākas ar http:// vai https://.");
    }
}
