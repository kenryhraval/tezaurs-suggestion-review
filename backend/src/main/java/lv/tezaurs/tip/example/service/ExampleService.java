package lv.tezaurs.tip.example.service;

import java.net.URI;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lv.tezaurs.tip.auth.service.CurrentUserService;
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
import lv.tezaurs.tip.review.entity.ReviewStatus;
import lv.tezaurs.tip.review.entity.ReviewType;
import lv.tezaurs.tip.review.repository.ReviewRepository;
import lv.tezaurs.tip.sense.entity.Sense;
import lv.tezaurs.tip.sense.repository.SenseRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class ExampleService {
    private static final int MAX_EXAMPLES_PER_REVIEW = 5_000;

    private final ReviewRepository reviewRepository;
    private final ExampleRepository exampleRepository;
    private final CurrentUserService currentUserService;
    private final SenseRepository senseRepository;

    @Transactional(readOnly = true)
    public SavedExamplePage getExamplesPage(UUID reviewId, ExampleSource source, Corpus corpus, String query,
            boolean unassigned, boolean approvedOnly, int requestedPage, int pageSize) {
        Review review = requireReviewWithKnownType(reviewId);

        return findExamplesPage(review, source, corpus, query.strip(), null, unassigned, approvedOnly,
                requestedPage, pageSize);
    }

    @Transactional(readOnly = true)
    public SavedExamplePage getSenseExamplesPage(UUID reviewId, UUID senseId, boolean approvedOnly,
            int requestedPage, int pageSize) {
        Review review = requireReviewWithKnownType(reviewId);

        senseRepository.findByIdAndReviewId(senseId, reviewId)
                .filter(sense -> Objects.equals(sense.getTargetEntryId(), review.getMatchedEntryId()))
                .orElseThrow(() -> new NotFoundException("Nozīme šajā perēklī netika atrasta."));

        return findExamplesPage(review, null, null, "", senseId, false, approvedOnly, requestedPage, pageSize);
    }

    private SavedExamplePage findExamplesPage(Review review, ExampleSource source, Corpus corpus, String query,
            UUID senseId, boolean unassigned, boolean approvedOnly, int requestedPage, int pageSize) {
        UUID reviewId = review.getId();
        Integer matchedEntryId = review.getMatchedEntryId();

        var countsByApproval = exampleRepository.countSavedExamplesByApprovalForCurrentEntry(
                reviewId, matchedEntryId, source, corpus, query, senseId, unassigned);
        long totalExampleCount = countsByApproval.stream().mapToLong(ExampleRepository.ApprovalCount::getTotal).sum();
        long approvedExampleCount = countsByApproval.stream()
                .filter(ExampleRepository.ApprovalCount::getApproved)
                .mapToLong(ExampleRepository.ApprovalCount::getTotal).sum();

        long matchingExampleCount = approvedOnly ? approvedExampleCount : totalExampleCount;
        int totalPages = Math.toIntExact(Math.ceilDiv(matchingExampleCount, pageSize));
        int lastPage = Math.max(0, totalPages - 1);
        int returnedPage = Math.min(requestedPage, lastPage);

        List<ExampleResponse> examples = totalPages == 0 ? List.of()
                : exampleRepository.findSavedExamplePageForCurrentEntry(reviewId, matchedEntryId, source, corpus,
                        query, senseId, unassigned, approvedOnly, PageRequest.of(returnedPage, pageSize))
                        .stream().map(ExampleResponse::from).toList();

        return new SavedExamplePage(examples, returnedPage, totalPages, matchingExampleCount, approvedExampleCount);
    }

    @Transactional(readOnly = true)
    public Map<Long, CorpusSearchResponse.SavedExample> findSavedCorpusExamplesForCurrentEntry(UUID reviewId, Corpus corpus,
            List<Long> tokenNumbers) {
        Review review = requireReviewWithKnownType(reviewId);
        if (tokenNumbers.isEmpty()) return Map.of();
        return exampleRepository.findSavedCorpusExamplesForCurrentEntry(reviewId, review.getMatchedEntryId(), corpus, tokenNumbers)
                .stream().collect(Collectors.toMap(Example::getTokenNumber,
                        example -> new CorpusSearchResponse.SavedExample(example.getId(), example.isApproved(),
                                example.getSense() == null ? null : example.getSense().getId())));
    }

    @Transactional(readOnly = true)
    public SavedExampleCounts getExampleCountsBySense(UUID reviewId) {
        Review review = requireReviewWithKnownType(reviewId);

        var exampleCounts = exampleRepository.countSavedExamplesBySenseForCurrentEntry(reviewId, review.getMatchedEntryId());
        var countsBySense = new HashMap<UUID, Long>();
        long totalExampleCount = 0;
        long unassignedExampleCount = 0;

        for (var senseCount : exampleCounts) {
            UUID senseId = senseCount.getSenseId();
            long exampleCount = senseCount.getTotal();

            totalExampleCount += exampleCount;
            if (senseId == null) {
                unassignedExampleCount = exampleCount;
            } else {
                countsBySense.put(senseId, exampleCount);
            }
        }

        return new SavedExampleCounts(totalExampleCount, unassignedExampleCount, countsBySense);
    }

    @Transactional(readOnly = true)
    public List<SavedExampleSourceCount> getExampleCountsBySource(UUID reviewId, String query) {
        Review review = requireReviewWithKnownType(reviewId);

        var countsBySource = exampleRepository.countSavedExamplesBySourceForCurrentEntry(
                reviewId, review.getMatchedEntryId(), query.strip());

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
    public ExampleResponse saveExample(UUID reviewId, SaveExampleRequest request, String authorization) {
        return saveExamples(reviewId, List.of(request), authorization).getFirst();
    }

    @Transactional
    public List<ExampleResponse> saveExamples(UUID reviewId, List<SaveExampleRequest> requests, String authorization) {
        Review review = requireEditableReview(reviewId);
        String username = currentUserService.usernameFrom(authorization).orElse(null);

        long savedExampleCount = exampleRepository.countByReviewId(reviewId);
        List<ExampleResponse> savedExamples = new ArrayList<>(requests.size());

        for (SaveExampleRequest request : requests) {
            validateExample(request);
            Optional<Example> existingExample = findExistingCorpusExample(review, request);
            if (existingExample.isPresent()) {
                savedExamples.add(ExampleResponse.from(existingExample.get()));
                continue;
            }

            if (savedExampleCount >= MAX_EXAMPLES_PER_REVIEW) {
                throw new ConflictException("Perēklim var pievienot līdz " + MAX_EXAMPLES_PER_REVIEW + " piemēriem.");
            }

            Example savedExample = exampleRepository.save(new Example(reviewId, request, username));
            savedExamples.add(ExampleResponse.from(savedExample));
            savedExampleCount++;
        }

        return savedExamples;
    }

    @Transactional
    public void deleteExample(UUID reviewId, UUID exampleId) {
        requireEditableReview(reviewId);
        Example example = exampleRepository.findByIdAndReviewId(exampleId, reviewId)
                .orElseThrow(() -> new NotFoundException("Piemērs šajā perēklī netika atrasts."));

        if (example.isApproved()) {
            throw new ConflictException("Pirms piemēra dzēšanas atceliet tā apstiprinājumu.");
        }
        exampleRepository.delete(example);
    }

    @Transactional
    public void deleteUnapprovedExamplesBySource(UUID reviewId, Corpus corpus) {
        Review review = requireEditableReview(reviewId);
        ExampleSource source = corpus == null ? ExampleSource.EXTERNAL : ExampleSource.CORPUS;

        List<Example> removableExamples = exampleRepository
                .findFilteredForReviewAndCurrentEntry(reviewId, review.getMatchedEntryId(), source, corpus, "", null, false)
                .stream()
                .filter(example -> !example.isApproved())
                .toList();

        exampleRepository.deleteAll(removableExamples);
    }

    @Transactional
    public ExampleResponse updateExample(UUID reviewId, UUID exampleId, UpdateExampleRequest request) {
        Review review = requireEditableReview(reviewId);
        Example example = exampleRepository.findByIdAndReviewId(exampleId, reviewId)
                .orElseThrow(() -> new NotFoundException("Piemērs šajā perēklī netika atrasts."));
        if (example.getSense() != null && !Objects.equals(
                example.getSense().getTargetEntryId(), review.getMatchedEntryId())) {
            throw new ConflictException("Piemērs piesaistīts citai šī perēkļa šķirkļa izvēlei.");
        }
        UUID senseId = request.senseId();
        Sense target = null;
        if (senseId != null) {
            target = senseRepository.findByIdAndReviewId(senseId, reviewId)
                    .orElseThrow(() -> new NotFoundException("Nozīme šajā perēklī netika atrasta."));
            if (!Objects.equals(target.getTargetEntryId(), review.getMatchedEntryId())) {
                throw new ConflictException("Nozīme nepieder pašreizējai šķirkļa izvēlei.");
            }
        }

        if (request.approved() && target == null) {
            throw new ConflictException("Pirms piemēra apstiprināšanas piesaistiet to nozīmei.");
        }

        example.reassignTo(target);
        example.setApproved(request.approved());
        return ExampleResponse.from(example);
    }

    private Review requireReviewWithKnownType(UUID reviewId) {
        Review review = reviewRepository.findById(reviewId)
                .orElseThrow(() -> new NotFoundException("Perēklis “" + reviewId + "” netika atrasts."));

        if (review.getType() == ReviewType.UNKNOWN) {
            throw new ConflictException("Vispirms veiciet pārbaudi Tēzaurā.");
        }
        return review;
    }

    private Review requireEditableReview(UUID reviewId) {
        Review review = reviewRepository.findLockedById(reviewId)
                .orElseThrow(() -> new NotFoundException("Perēklis “" + reviewId + "” netika atrasts."));

        if (review.getType() == ReviewType.UNKNOWN) {
            throw new ConflictException("Vispirms veiciet pārbaudi Tēzaurā.");
        }
        if (review.getStatus() != ReviewStatus.IN_PROGRESS) {
            throw new ConflictException("Izmaiņas iespējamas tikai stāvoklī “Apstrādē”.");
        }

        return review;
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

    private Optional<Example> findExistingCorpusExample(Review review, SaveExampleRequest request) {
        if (request.source() != ExampleSource.CORPUS) {
            return Optional.empty();
        }

        return exampleRepository.findByReviewIdAndCorpusAndTokenNumber(review.getId(), request.corpus(), request.tokenNumber())
                .map(example -> {
                    if (example.getSense() != null
                            && !Objects.equals(example.getSense().getTargetEntryId(), review.getMatchedEntryId())) {
                        throw new ConflictException("Piemērs jau piesaistīts iepriekš izvēlētā šķirkļa nozīmei.");
                    }
                    return example;
                });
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
