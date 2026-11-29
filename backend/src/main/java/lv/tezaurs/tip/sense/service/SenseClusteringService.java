package lv.tezaurs.tip.sense.service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import lv.tezaurs.tip.common.error.ConflictException;
import lv.tezaurs.tip.common.error.NotFoundException;
import lv.tezaurs.tip.common.error.SenseModelException;
import lv.tezaurs.tip.example.entity.Example;
import lv.tezaurs.tip.example.repository.ExampleRepository;
import lv.tezaurs.tip.model.dto.ClusteringResponseFromModel;
import lv.tezaurs.tip.model.dto.SenseRequestForModel;
import lv.tezaurs.tip.model.service.CommercialModelService;
import lv.tezaurs.tip.model.service.TezaursModelService;
import lv.tezaurs.tip.review.entity.Review;
import lv.tezaurs.tip.review.entity.ReviewStatus;
import lv.tezaurs.tip.review.entity.ReviewType;
import lv.tezaurs.tip.review.repository.ReviewRepository;
import lv.tezaurs.tip.sense.dto.ClusterSensesRequest;
import lv.tezaurs.tip.sense.dto.SenseCluster;
import lv.tezaurs.tip.sense.dto.SenseResponse;
import lv.tezaurs.tip.sense.dto.UnassignedExamples;
import lv.tezaurs.tip.sense.entity.Sense;
import lv.tezaurs.tip.sense.repository.SenseRepository;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
@Slf4j
public class SenseClusteringService {
    private static final Set<String> NOISE_CODES = Set.of("NE", "ERR", "MWE", "UNK", "?");

    private final ReviewRepository reviewRepository;
    private final ExampleRepository exampleRepository;
    private final CommercialModelService commercialModelService;
    private final TezaursModelService tezaursModelService;
    private final SenseRepository senseRepository;
    private final SenseService senseService;

    private record ModelExample(UUID exampleId, String formattedCitation) {
    }

    public List<SenseResponse> clusterExamples(UUID reviewId, ClusterSensesRequest request) {
        Review review = requireEditableReview(reviewId);
        boolean usesTezaursModel = tezaursModelService.hasModel(request.modelId());

        List<Example> savedExamples = exampleRepository.findForReviewAndCurrentEntry(reviewId, review.getMatchedEntryId());
        List<ModelExample> submittedExamples = prepareExamplesForClustering(review, savedExamples, usesTezaursModel);
        if (submittedExamples.isEmpty()) {
            throw new ConflictException("Atlasiet vismaz vienu neapstiprinātu piemēru ar meklēto vārdu.");
        }

        List<Sense> savedSenses = senseRepository.findAllByReviewIdAndTargetEntryIdOrderByOrderNoAscIdAsc(
                reviewId, review.getMatchedEntryId());
        String lemma = review.getReviewedTerm();
        var context = ModelSenseInputFormatter.context(savedSenses, savedExamples, lemma);
        List<String> usages = submittedExamples.stream().map(ModelExample::formattedCitation).toList();
        var modelRequest = new SenseRequestForModel(lemma, usages, context);

        ClusteringResponseFromModel modelResponse = usesTezaursModel
                ? tezaursModelService.cluster(request.modelId(), modelRequest)
                : commercialModelService.cluster(request.modelId(), modelRequest);
        List<SenseCluster> senseClusters = resolveSenseClusters(
                reviewId, request.modelId(), modelResponse, submittedExamples, savedSenses);

        // If an example is listed as both a sense member and noise, keep its sense assignment.
        Set<UUID> reportedExampleIds = new HashSet<>();
        senseClusters.forEach(cluster -> reportedExampleIds.addAll(cluster.exampleIds()));
        List<UnassignedExamples> unassignedExamples = resolveUnassignedExamples(
                modelResponse.noise(), submittedExamples, reportedExampleIds);

        return senseService.applyClusteringResults(
                reviewId, review.getMatchedEntryId(), senseClusters, unassignedExamples);
    }

    private List<UnassignedExamples> resolveUnassignedExamples(List<ClusteringResponseFromModel.NoiseCluster> noiseClusters,
            List<ModelExample> submittedExamples, Set<UUID> reportedExampleIds) {
        if (noiseClusters == null) {
            return List.of();
        }

        List<UnassignedExamples> unassigned = new ArrayList<>();
        for (var noiseCluster : noiseClusters) {
            if (noiseCluster == null || noiseCluster.usages() == null || noiseCluster.id() == null || !NOISE_CODES.contains(noiseCluster.id())) {
                continue;
            }

            List<UUID> exampleIds = new ArrayList<>();
            for (Integer usageNumber : noiseCluster.usages()) {
                if (usageNumber == null || usageNumber < 1 || usageNumber > submittedExamples.size()) {
                    continue;
                }

                UUID exampleId = submittedExamples.get(usageNumber - 1).exampleId();
                if (reportedExampleIds.add(exampleId)) {
                    exampleIds.add(exampleId);
                }
            }

            if (!exampleIds.isEmpty()) {
                unassigned.add(new UnassignedExamples(noiseCluster.id(), noiseCluster.meaning(), exampleIds));
            }
        }

        return unassigned;
    }

    private List<SenseCluster> resolveSenseClusters(UUID reviewId, String modelId,
            ClusteringResponseFromModel modelResponse, List<ModelExample> submittedExamples, List<Sense> submittedSenses) {
        if (modelResponse == null || modelResponse.senses() == null) {
            throw rejectedModelResponse(reviewId, modelId, "Missing senses list");
        }

        // S1, S2, ... match the positions of the senses sent to the model.
        Map<String, Sense> sensesByLabel = new HashMap<>();
        for (int index = 0; index < submittedSenses.size(); index++) {
            sensesByLabel.put("S" + (index + 1), submittedSenses.get(index));
        }

        Set<Integer> assignedUsageNumbers = new HashSet<>();
        List<SenseCluster> senseClusters = new ArrayList<>();
        for (var cluster : modelResponse.senses()) {
            if (cluster == null || cluster.id() == null || cluster.usages() == null) {
                throw rejectedModelResponse(reviewId, modelId, "Invalid sense cluster");
            }

            Sense existingSense = sensesByLabel.get(cluster.id());
            boolean knownSense = "existing".equals(cluster.kind()) && existingSense != null;
            boolean newSense = "new".equals(cluster.kind()) && cluster.id().matches("J[1-9][0-9]*");
            if (!knownSense && !newSense) {
                throw rejectedModelResponse(reviewId, modelId, "Unknown sense cluster");
            }

            String definition = Objects.toString(cluster.definition(), "");
            if (newSense && definition.isBlank()) {
                continue;
            }

            List<UUID> exampleIds = resolveAssignedExampleIds(
                    reviewId, modelId, cluster.usages(), submittedExamples, assignedUsageNumbers);
            if (newSense) {
                senseClusters.add(new SenseCluster(definition.trim(), null, exampleIds,
                        cluster.why(), cluster.type(), cluster.confidence()));
            } else if (!exampleIds.isEmpty()) {
                senseClusters.add(new SenseCluster(existingSense.getGloss(), existingSense.getId(), exampleIds));
            }
        }

        return senseClusters;
    }

    private List<UUID> resolveAssignedExampleIds(UUID reviewId, String modelId, List<Integer> usageNumbers,
            List<ModelExample> submittedExamples, Set<Integer> assignedUsageNumbers) {
        List<UUID> exampleIds = new ArrayList<>();
        int duplicates = 0;
        for (Integer usageNumber : usageNumbers) {
            if (usageNumber == null || usageNumber < 1 || usageNumber > submittedExamples.size()) {
                throw rejectedModelResponse(reviewId, modelId,
                        "Cluster contains example numbers not supplied in the request");
            }
            if (assignedUsageNumbers.add(usageNumber)) {
                exampleIds.add(submittedExamples.get(usageNumber - 1).exampleId());
            } else {
                duplicates++;
            }
        }

        if (duplicates > 0) {
            log.warn("AI clustering contained duplicate example assignments: reviewId={}, modelId={}, duplicates={}; kept first assignment",
                    reviewId, modelId, duplicates);
        }

        return List.copyOf(exampleIds);
    }

    private List<ModelExample> prepareExamplesForClustering(Review review, List<Example> savedExamples,
            boolean usesTezaursModel) {
        String lemma = review.getReviewedTerm();

        return savedExamples.stream()
                .filter(example -> !example.isApproved())
                .filter(example -> example.getSense() == null || Objects.equals(
                        example.getSense().getTargetEntryId(), review.getMatchedEntryId()))
                .sorted(Comparator.comparing(SenseClusteringService::hasSenseOrNoiseLabel))
                .map(example -> new ModelExample(example.getId(), usesTezaursModel
                        ? ModelSenseInputFormatter.markedUsage(example, lemma)
                        : ModelSenseInputFormatter.formatUsage(example, lemma)))
                .filter(example -> example.formattedCitation() != null)
                .limit(TezaursModelService.MAX_CLUSTERING_USAGES)
                .toList();
    }

    private static boolean hasSenseOrNoiseLabel(Example example) {
        return example.getSense() != null || example.getModelNoiseCode() != null;
    }

    private Review requireEditableReview(UUID reviewId) {
        Review review = reviewRepository.findById(reviewId)
                .orElseThrow(() -> new NotFoundException("Perēklis “" + reviewId + "” netika atrasts."));
        if (review.getStatus() != ReviewStatus.IN_PROGRESS) {
            throw new ConflictException("Izmaiņas iespējamas tikai stāvoklī “Apstrādē”.");
        }
        if (review.getType() == ReviewType.UNKNOWN) {
            throw new ConflictException("Vispirms veiciet pārbaudi Tēzaurā.");
        }

        return review;
    }

    private static SenseModelException rejectedModelResponse(UUID reviewId, String modelId, String reason) {
        log.warn("AI response rejected: reviewId={}, modelId={}, operation=clustering, reason={}",
                reviewId, modelId == null || modelId.isBlank() ? "(default)" : modelId, reason);

        return new SenseModelException(new IllegalArgumentException(reason));
    }
}
