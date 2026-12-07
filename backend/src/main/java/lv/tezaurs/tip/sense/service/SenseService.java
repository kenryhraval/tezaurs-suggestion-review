package lv.tezaurs.tip.sense.service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import lv.tezaurs.tip.common.error.ConflictException;
import lv.tezaurs.tip.example.entity.Example;
import lv.tezaurs.tip.example.repository.ExampleRepository;
import lv.tezaurs.tip.review.entity.Review;
import lv.tezaurs.tip.review.service.ReviewEditService;
import lv.tezaurs.tip.example.service.ExampleService;
import lv.tezaurs.tip.sense.dto.SaveSenseRequest;
import lv.tezaurs.tip.sense.dto.SenseCluster;
import lv.tezaurs.tip.sense.dto.SenseResponse;
import lv.tezaurs.tip.sense.dto.UnassignedExamples;
import lv.tezaurs.tip.sense.entity.Sense;
import lv.tezaurs.tip.sense.entity.SenseOrigin;
import lv.tezaurs.tip.sense.repository.SenseRepository;
import lv.tezaurs.tip.tezaurs.repository.TezaursSenseRepository;
import lv.tezaurs.tip.tezaurs.service.TezaursFlagService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class SenseService {
    // existing senses first, then approved new ones by orderNo; unapproved senses come last.
    private static final Comparator<Sense> BY_ORDER = Comparator
            .comparing((Sense sense) -> sense.getExistingSenseId() == null)
            .thenComparing(Sense::getOrderNo, Comparator.nullsLast(Comparator.naturalOrder()));

    private final SenseRepository senseRepository;
    private final TezaursSenseRepository tezaursSenseRepository;
    private final TezaursFlagService flagService;
    private final ExampleRepository exampleRepository;
    private final ReviewEditService reviewEdits;

    @Transactional(readOnly = true)
    public List<SenseResponse> findAllForReview(UUID reviewId) {
        reviewEdits.getRequiredReview(reviewId);
        return toResponses(findSenses(reviewId));
    }

    @Transactional
    public void initializeDraftSenses(UUID reviewId, String authorization) {
        Review review = lockReviewForSenseEdit(reviewId, authorization);
        List<Sense> senses = findSenses(reviewId);
        ensureExistingSenseReferences(review, senses);
        if (senses.stream().anyMatch(sense -> sense.getExistingSenseId() == null)) {
            return;
        }

        Set<String> submittedDefinitions = new LinkedHashSet<>();
        review.getSuggestions().stream()
                .sorted(Comparator.comparing(link -> link.getSourceSuggestion().getId()))
                .forEach(link -> {
                    String gloss = link.getSourceSuggestion().getGloss();
                    if (gloss != null && !gloss.isBlank()) {
                        submittedDefinitions.add(gloss.trim());
                    }
                });

        for (String gloss : submittedDefinitions) {
            Sense sense = new Sense(reviewId);
            sense.setOrigin(SenseOrigin.SUGGESTED);
            sense.setGloss(gloss);
            senseRepository.save(sense);
        }
    }

    @Transactional
    public List<SenseResponse> create(UUID reviewId, SaveSenseRequest request, String authorization) {
        Review review = lockReviewForSenseEdit(reviewId, authorization);
        List<Sense> senses = findSenses(reviewId);
        Sense sense = new Sense(reviewId);
        sense.setOrigin(SenseOrigin.MANUAL);
        senses.add(sense);

        saveSense(review, sense, request, senses, authorization);
        return toResponses(senses);
    }

    @Transactional
    public List<SenseResponse> update(UUID reviewId, UUID senseId, SaveSenseRequest request, String authorization) {
        Review review = lockReviewForSenseEdit(reviewId, authorization);
        List<Sense> senses = findSenses(reviewId);
        Sense sense = requireSense(senseId, senses);
        if (sense.getExistingSenseId() != null) {
            throw new ConflictException("Esošas Tēzaura nozīmes datus labo Tēzaura redaktorā.");
        }

        saveSense(review, sense, request, senses, authorization);
        return toResponses(senses);
    }

    @Transactional
    public List<SenseResponse> delete(UUID reviewId, UUID senseId, String authorization) {
        lockReviewForSenseEdit(reviewId, authorization);
        List<Sense> senses = findSenses(reviewId);
        Sense sense = requireSense(senseId, senses);
        if (sense.getExistingSenseId() != null) {
            throw new ConflictException("Esošu Tēzaura nozīmi šeit nevar dzēst.");
        }
        if (senses.stream().anyMatch(child -> senseId.equals(child.getParentSenseId()))) {
            throw new ConflictException("Pirms pamatnozīmes dzēšanas pārvietojiet vai dzēsiet tās apakšnozīmes.");
        }

        List.copyOf(sense.getExamples()).forEach(example -> ExampleService.assignToSense(example, null));
        senseRepository.delete(sense);
        senses.remove(sense);
        renumberSiblings(senses, sense.getParentSenseId());
        return toResponses(senses);
    }

    @Transactional
    public List<SenseResponse> merge(UUID reviewId, UUID sourceSenseId, UUID targetSenseId, String authorization) {
        lockReviewForSenseEdit(reviewId, authorization);
        List<Sense> senses = findSenses(reviewId);
        Sense source = requireSense(sourceSenseId, senses);
        Sense target = requireSense(targetSenseId, senses);
        if (source.getId().equals(target.getId())) {
            throw new ConflictException("Nozīmi nevar apvienot pašu ar sevi.");
        }
        if (source.getExistingSenseId() != null) {
            throw new ConflictException("Esošu Tēzaura nozīmi šeit nevar apvienot ar citu nozīmi.");
        }

        List<Sense> children = senses.stream()
                .filter(sense -> sourceSenseId.equals(sense.getParentSenseId())).toList();
        if (!children.isEmpty()) {
            if (target.getParentSenseId() != null) {
                throw new ConflictException("Nozīmi ar apakšnozīmēm var apvienot tikai ar pamatnozīmi.");
            }
            if (target.getExistingSenseId() == null && !target.isApproved()
                    && children.stream().anyMatch(Sense::isApproved)) {
                throw new ConflictException("Vispirms apstipriniet mērķa pamatnozīmi, lai saglabātu apakšnozīmju apstiprinājumus.");
            }
        }

        // Subsenses in the draft join the end of the target's subsenses, keeping their order.
        for (Sense child : children.stream().sorted(BY_ORDER).toList()) {
            Integer orderNo = child.getOrderNo() == null ? null : nextOrderNo(senses, targetSenseId);
            child.setParentSenseId(targetSenseId);
            child.setOrderNo(orderNo);
        }
        List.copyOf(source.getExamples()).forEach(example -> ExampleService.assignToSense(example, target));
        senseRepository.delete(source);
        senses.remove(source);
        renumberSiblings(senses, source.getParentSenseId());

        return toResponses(senses);
    }

    @Transactional
    public String moveToReview(UUID reviewId, UUID senseId, UUID targetReviewId) {
        List<Sense> senses = findSenses(reviewId);
        Sense sense = requireSense(senseId, senses);
        if (sense.getExistingSenseId() != null) {
            throw new ConflictException("Esošu Tēzaura nozīmi nevar atdalīt.");
        }
        if (senses.stream().anyMatch(child -> senseId.equals(child.getParentSenseId()))) {
            throw new ConflictException("Pirms nozīmes atdalīšanas pārvietojiet vai dzēsiet tās apakšnozīmes.");
        }

        senses.remove(sense);
        renumberSiblings(senses, sense.getParentSenseId());
        exampleRepository.moveSenseExamplesToReview(senseId, targetReviewId);
        senseRepository.moveToReview(senseId, targetReviewId);
        return sense.getGloss(); // for the history
    }

    @Transactional
    public List<SenseResponse> move(UUID reviewId, UUID senseId, UUID adjacentSenseId, String authorization) {
        Review review = lockReviewForSenseEdit(reviewId, authorization);
        reviewEdits.requireCanReorderSenses(review, authorization);
        List<Sense> senses = findSenses(reviewId);
        Sense sense = requireSense(senseId, senses);
        Sense adjacent = requireSense(adjacentSenseId, senses);

        List<Sense> siblings = senses.stream()
                .filter(Sense::isApprovedDraft)
                .filter(item -> Objects.equals(item.getParentSenseId(), sense.getParentSenseId()))
                .toList();
        if (!siblings.contains(sense) || !siblings.contains(adjacent)
                || Math.abs(sense.getOrderNo() - adjacent.getOrderNo()) != 1) {
            throw new ConflictException("Var mainīt tikai blakus esošu apstiprinātu nozīmju secību.");
        }

        Integer order = sense.getOrderNo();
        sense.setOrderNo(adjacent.getOrderNo());
        adjacent.setOrderNo(order);

        return toResponses(senses);
    }

    private void saveSense(Review review, Sense sense, SaveSenseRequest request, List<Sense> senses,
            String authorization) {
        if (request.gloss().isBlank()) {
            throw new ConflictException("Nozīmei jānorāda skaidrojums.");
        }
        boolean approved = request.approved() == null ? sense.isApproved() : request.approved();
        validateParent(review, sense.getId(), request, senses, approved);
        if (request.flags() != null) {
            flagService.validate("S", request.flags());
        }
        if (approved) {
            reviewEdits.requireCanApproveSense(review, authorization);
        }
        if (!approved && senses.stream().anyMatch(child -> child.isApprovedDraft()
                && sense.getId().equals(child.getParentSenseId()))) {
            throw new ConflictException("Vispirms atceliet šīs pamatnozīmes apakšnozīmju apstiprinājumu.");
        }

        // A sense joins the end of its siblings when it enters the draft or changes parent there;
        // the siblings it leaves close the gap.
        UUID previousParentId = sense.getParentSenseId();
        boolean parentChanged = !Objects.equals(previousParentId, request.parentSenseId());
        boolean leavesSiblings = sense.isApproved() && (!approved || parentChanged);
        boolean joinsSiblings = approved && (!sense.isApproved() || parentChanged);
        Integer orderNo = !approved ? null
                : joinsSiblings ? nextOrderNo(senses, request.parentSenseId())
                : sense.getOrderNo();

        sense.setGloss(request.gloss().trim());
        sense.setParentSenseId(request.parentSenseId());
        sense.setApproved(approved);
        sense.setOrderNo(orderNo);
        if (request.flags() != null) {
            sense.setFlags(new HashMap<>(request.flags()));
        }
        if (leavesSiblings) {
            renumberSiblings(senses, previousParentId);
        }

        senseRepository.save(sense);
    }

    private void validateParent(Review review, UUID senseId, SaveSenseRequest request, List<Sense> senses, boolean approved) {
        if (senseId.equals(request.parentSenseId())) {
            throw new ConflictException("Nozīmi nevar pakārtot pašai sev.");
        }
        if (request.parentSenseId() == null) return;

        Sense parent = requireSense(request.parentSenseId(), senses);
        if (parent.getParentSenseId() != null) {
            throw new ConflictException("Apakšnozīmi var pakārtot tikai pamatnozīmei. Atļauti divi nozīmju līmeņi.");
        }
        if (approved && !parent.isApprovedDraft() && parent.getExistingSenseId() == null) {
            throw new ConflictException("Vispirms apstipriniet virsnozīmi.");
        }
        if (senses.stream().anyMatch(child -> senseId.equals(child.getParentSenseId()))) {
            throw new ConflictException("Pamatnozīmi ar apakšnozīmēm nevar pārvērst par apakšnozīmi.");
        }
    }

    @Transactional
    public List<SenseResponse> applyClusteringResults(UUID reviewId, Integer expectedEntryId,
            List<SenseCluster> senseClusters, List<UnassignedExamples> unassignedExamples, String authorization) {
        Review review = lockReviewForSenseEdit(reviewId, authorization);
        if (!Objects.equals(review.getMatchedEntryId(), expectedEntryId)) {
            throw new ConflictException("Pārbaudes Tēzaurā izvēle ir mainījusies. Atkārtojiet klasterēšanu.");
        }

        List<Sense> senses = findSenses(reviewId);
        Map<UUID, Sense> savedSensesById = new HashMap<>();
        senses.forEach(sense -> savedSensesById.put(sense.getId(), sense));

        Map<UUID, Example> examplesById = new HashMap<>();
        exampleRepository.findForReview(reviewId)
                .forEach(example -> examplesById.put(example.getId(), example));

        // Recheck the saved data after the model call, before applying any changes.
        for (SenseCluster cluster : senseClusters) {
            if (cluster.senseId() != null && !savedSensesById.containsKey(cluster.senseId())) {
                throw new ConflictException("Nozīme vairs nav pieejama. Atkārtojiet klasterēšanu.");
            }
        }

        Set<UUID> reportedExampleIds = new HashSet<>();
        for (SenseCluster cluster : senseClusters) {
            validateClusteringExamples(cluster.exampleIds(), examplesById, reportedExampleIds);
        }
        for (UnassignedExamples unassigned : unassignedExamples) {
            validateClusteringExamples(unassigned.exampleIds(), examplesById, reportedExampleIds);
        }

        for (SenseCluster cluster : senseClusters) {
            Sense targetSense = savedSensesById.get(cluster.senseId());
            if (targetSense == null) {
                Sense proposedSense = new Sense(UUID.randomUUID(), reviewId, cluster.description(), null, null);
                proposedSense.setOrigin(SenseOrigin.CLUSTERED);
                proposedSense.setModelReason(cluster.reason());
                proposedSense.setModelSenseType(cluster.senseType());
                proposedSense.setModelConfidence(cluster.confidence());

                targetSense = senseRepository.save(proposedSense);
                senses.add(targetSense);
            }

            for (UUID exampleId : cluster.exampleIds()) {
                ExampleService.assignToSense(examplesById.get(exampleId), targetSense);
            }
        }

        for (UnassignedExamples unassigned : unassignedExamples) {
            for (UUID exampleId : unassigned.exampleIds()) {
                examplesById.get(exampleId).setModelNoise(unassigned.code(), unassigned.reason());
            }
        }

        return toResponses(senses);
    }

    private void validateClusteringExamples(List<UUID> exampleIds, Map<UUID, Example> examplesById,
            Set<UUID> reportedExampleIds) {
        for (UUID exampleId : exampleIds) {
            Example example = examplesById.get(exampleId);
            if (example == null || example.isApproved() || !reportedExampleIds.add(exampleId)) {
                throw new ConflictException("Piemēri mainījušies vai nepieder šim perēklim. Atkārtojiet klasterēšanu.");
            }
        }
    }

    @Transactional
    public SenseResponse saveGeneratedDefinition(UUID reviewId, Integer expectedEntryId, UUID senseId, String definition, String authorization) {
        Review review = lockReviewForSenseEdit(reviewId, authorization);
        if (!Objects.equals(review.getMatchedEntryId(), expectedEntryId)) {
            throw new ConflictException("Pārbaudes Tēzaurā izvēle ir mainījusies. Atkārtojiet skaidrojumu ģenerēšanu.");
        }

        Sense sense = requireSense(senseId, findSenses(reviewId));

        sense.setGeneratedDefinition(definition);
        return SenseResponse.from(sense);
    }

    private void ensureExistingSenseReferences(Review review, List<Sense> senses) {
        if (review.getMatchedEntryId() == null) return;
        Map<Integer, Sense> references = new HashMap<>();
        senses.stream().filter(sense -> sense.getExistingSenseId() != null)
                .forEach(sense -> references.put(sense.getExistingSenseId(), sense));
        var dictionarySenses = tezaursSenseRepository.findOrderedByEntryId(review.getMatchedEntryId());
        List<Sense> added = new ArrayList<>();
        for (var existing : dictionarySenses) {
            if (references.containsKey(existing.getId())) continue;

            String gloss = existing.getGloss();
            if (gloss == null || gloss.isBlank()) gloss = "Skaidrojums nav norādīts.";
            Sense reference = senseRepository.save(new Sense(UUID.randomUUID(), review.getId(), gloss, existing.getId(), null));
            senses.add(reference);
            added.add(reference);
            references.put(existing.getId(), reference);
        }
        for (var existing : dictionarySenses) {
            Sense parent = references.get(existing.getParentSenseId());
            references.get(existing.getId()).setParentSenseId(parent == null ? null : parent.getId());
        }

        // Added in dictionary order, so appending keeps the order; renumbering then moves them
        // before any new senses already approved under the same parent.
        for (Sense reference : added) {
            reference.setOrderNo(nextOrderNo(senses, reference.getParentSenseId()));
        }
        added.stream().map(Sense::getParentSenseId).distinct().forEach(parentId -> renumberSiblings(senses, parentId));
    }

    // Numbers the draft senses under one parent 1, 2, 3… after every change.
    private void renumberSiblings(List<Sense> senses, UUID parentId) {
        List<Sense> siblings = numberedSiblings(senses, parentId).sorted(BY_ORDER).toList();
        for (int index = 0; index < siblings.size(); index++) {
            siblings.get(index).setOrderNo(index + 1);
        }
    }

    private int nextOrderNo(List<Sense> senses, UUID parentId) {
        return numberedSiblings(senses, parentId).mapToInt(Sense::getOrderNo).max().orElse(0) + 1;
    }

    private Stream<Sense> numberedSiblings(List<Sense> senses, UUID parentId) {
        return senses.stream()
                .filter(sense -> sense.getOrderNo() != null && Objects.equals(sense.getParentSenseId(), parentId));
    }

    // Display order: each root sense followed by its subsenses, both by BY_ORDER.
    private List<SenseResponse> toResponses(List<Sense> senses) {
        List<SenseResponse> responses = new ArrayList<>();
        senses.stream().filter(sense -> sense.getParentSenseId() == null).sorted(BY_ORDER).forEach(root -> {
            responses.add(SenseResponse.from(root));
            senses.stream().filter(sense -> root.getId().equals(sense.getParentSenseId())).sorted(BY_ORDER)
                    .map(SenseResponse::from).forEach(responses::add);
        });
        return responses;
    }

    private List<Sense> findSenses(UUID reviewId) {
        return new ArrayList<>(senseRepository.findAllByReviewIdOrderByCreatedAtAscIdAsc(reviewId));
    }


    private Sense requireSense(UUID senseId, List<Sense> senses) {
        return senses.stream().filter(sense -> sense.getId().equals(senseId)).findFirst()
                .orElseThrow(() -> new ConflictException("Nozīme nepieder šim perēklim."));
    }

    private Review lockReviewForSenseEdit(UUID reviewId, String authorization) {
        Review review = reviewEdits.lockRequiredReview(reviewId);
        reviewEdits.requireCanEditSenses(review, authorization);
        return review;
    }
}
