package lv.tezaurs.tip.sense.service;

import java.util.List;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import lv.tezaurs.tip.common.error.ConflictException;
import lv.tezaurs.tip.common.error.NotFoundException;
import lv.tezaurs.tip.common.error.SenseModelException;
import lv.tezaurs.tip.example.entity.Example;
import lv.tezaurs.tip.example.service.ExampleService;
import lv.tezaurs.tip.model.dto.DefinitionRequestForModel;
import lv.tezaurs.tip.model.dto.DefinitionResponseFromModel;
import lv.tezaurs.tip.model.dto.SenseRequestForModel;
import lv.tezaurs.tip.model.service.CommercialModelService;
import lv.tezaurs.tip.model.service.TezaursModelService;
import lv.tezaurs.tip.review.entity.Review;
import lv.tezaurs.tip.review.service.ReviewAccessService;
import lv.tezaurs.tip.sense.dto.GenerateDefinitionRequest;
import lv.tezaurs.tip.sense.dto.SenseResponse;
import lv.tezaurs.tip.sense.entity.Sense;
import lv.tezaurs.tip.sense.repository.SenseRepository;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
@Slf4j
public class SenseDefinitionService {
    // Approved examples of the sense sent to any model when generating its definition.
    private static final int MAX_DEFINITION_USAGES = 10;

    private final ExampleService exampleService;
    private final CommercialModelService commercialModelService;
    private final TezaursModelService tezaursModelService;
    private final SenseRepository senseRepository;
    private final ReviewAccessService reviewAccessService;
    private final SenseService senseService;

    public SenseResponse generateSenseDefinition(UUID reviewId, UUID senseId, GenerateDefinitionRequest request, String username) {
        Review review = reviewAccessService.getReview(reviewId);
        reviewAccessService.requireCanEditExamplesAndSenses(review, username);
        List<Sense> savedSenses = senseRepository.findAllByReviewIdOrderByCreatedAtAscIdAsc(reviewId);
        Sense targetSense = findTargetSense(savedSenses, senseId);
        List<Example> targetSenseExamples = approvedExamples(reviewId, senseId);

        if (targetSenseExamples.isEmpty()) {
            throw new ConflictException("Vispirms apstipriniet vismaz vienu šīs nozīmes piemēru.");
        }

        List<Sense> otherSenses = savedSenses.stream()
                .filter(sense -> !sense.getId().equals(senseId))
                .toList();
        String lemma = review.getReviewedTerm();
        DefinitionResponseFromModel modelResponse = tezaursModelService.hasModel(request.modelId())
                ? defineWithTezaurs(request.modelId(), lemma, targetSenseExamples, otherSenses)
                : defineWithCommercialModel(request.modelId(), lemma, targetSense, targetSenseExamples, otherSenses);

        String definition = modelResponse == null ? null : modelResponse.definition();
        if (definition == null || definition.isBlank() || definition.length() > 10000) {
            log.warn("AI definition rejected: reviewId={}, senseId={}, modelId={}", reviewId, senseId, request.modelId());
            throw new SenseModelException(new IllegalArgumentException("Definition is blank or exceeds 10000 characters"));
        }

        return senseService.saveGeneratedDefinition(reviewId, senseId, definition.trim(), username);
    }

    private Sense findTargetSense(List<Sense> senses, UUID senseId) {
        return senses.stream()
                .filter(sense -> sense.getId().equals(senseId))
                .findFirst()
                .orElseThrow(() -> new NotFoundException("Nozīme netika atrasta."));
    }

    private List<Example> approvedExamples(UUID reviewId, UUID senseId) {
        return exampleService.findForReview(reviewId).stream()
                .filter(Example::isApproved)
                .filter(example -> belongsToSense(example, senseId))
                .toList();
    }

    private DefinitionResponseFromModel defineWithCommercialModel(String modelId, String lemma,
            Sense targetSense, List<Example> targetSenseExamples, List<Sense> otherSenses) {
        List<String> targetExamples = targetSenseExamples.stream()
                .map(example -> ModelSenseInputFormatter.formatUsage(example, lemma))
                .limit(MAX_DEFINITION_USAGES)
                .toList();
        var target = new DefinitionRequestForModel.Sense(targetSense.getGloss(), targetExamples);
        List<DefinitionRequestForModel.Sense> context = otherSenses.stream()
                .map(sense -> new DefinitionRequestForModel.Sense(sense.getGloss(), List.of()))
                .toList();

        return commercialModelService.define(modelId, new DefinitionRequestForModel(lemma, target, context));
    }

    private DefinitionResponseFromModel defineWithTezaurs(String modelId, String lemma, List<Example> targetSenseExamples,
            List<Sense> otherSenses) {
        List<String> usages = targetSenseExamples.stream()
                .map(example -> ModelSenseInputFormatter.markedUsage(example, lemma))
                .filter(Objects::nonNull)
                .limit(MAX_DEFINITION_USAGES)
                .toList();

        if (usages.isEmpty()) {
            throw new ConflictException("Šīs nozīmes piemēros nevarēja atzīmēt meklēto vārdu.");
        }

        var context = ModelSenseInputFormatter.context(otherSenses, List.of(), lemma);

        return tezaursModelService.define(modelId, new SenseRequestForModel(lemma, usages, context));
    }

    private static boolean belongsToSense(Example example, UUID senseId) {
        return example.getSense() != null && example.getSense().getId().equals(senseId);
    }

}
