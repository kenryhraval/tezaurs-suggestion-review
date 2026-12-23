package lv.tezaurs.tip.sense.service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import lv.tezaurs.tip.common.error.ConflictException;
import lv.tezaurs.tip.common.error.NotFoundException;
import lv.tezaurs.tip.example.entity.Example;
import lv.tezaurs.tip.example.service.ExampleService;
import lv.tezaurs.tip.review.entity.Review;
import lv.tezaurs.tip.review.service.ReviewAccessService;
import lv.tezaurs.tip.sense.dto.SaveSenseRequest;
import lv.tezaurs.tip.sense.dto.SenseCluster;
import lv.tezaurs.tip.sense.dto.SenseResponse;
import lv.tezaurs.tip.sense.dto.UnassignedExamples;
import lv.tezaurs.tip.sense.entity.Sense;
import lv.tezaurs.tip.sense.entity.SenseOrigin;
import lv.tezaurs.tip.sense.repository.SenseRepository;
import lv.tezaurs.tip.tezaurs.service.TezaursService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class SenseService {
    // existing senses first, then approved new ones by orderNo; unapproved senses come last.
    private static final Comparator<Sense> BY_ORDER = Comparator
            .comparing((Sense sense) -> sense.getExistingSenseId() == null)
            .thenComparing(Sense::getOrderNo, Comparator.nullsLast(Comparator.naturalOrder()));

    private final SenseRepository senseRepository;
    private final TezaursService tezaursService;
    private final ExampleService exampleService;
    private final ReviewAccessService reviewAccessService;

    @Transactional(readOnly = true)
    public List<SenseResponse> findAllForReview(UUID reviewId) {
        reviewAccessService.getReview(reviewId);
        return toResponses(findSenses(reviewId));
    }

    @Transactional
    public void initializeDraftSenses(UUID reviewId, String username) {
        // Lock the review; requires status IN_PROGRESS, stage DRAFTING, a known type and an edit lock that allows the user.
        Review review = reviewAccessService.getAndLockReview(reviewId);
        reviewAccessService.requireCanEditDraft(review, username);

        List<Sense> senses = findSenses(reviewId);
        copyDictionarySenses(review, senses);
        // Drafting was started before: own senses exist, so the suggested definitions are not added again.
        if (senses.stream().anyMatch(sense -> sense.getExistingSenseId() == null)) {
            return;
        }

        // Each distinct suggested definition becomes an unapproved sense.
        Set<String> submittedDefinitions = new LinkedHashSet<>();
        review.getSuggestions().forEach(link -> {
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
    public List<SenseResponse> create(UUID reviewId, SaveSenseRequest request, String username) {
        // Lock the review; requires status IN_PROGRESS, stage DRAFTING, a known type and an edit lock that allows the user.
        Review review = reviewAccessService.getAndLockReview(reviewId);
        reviewAccessService.requireCanEditDraft(review, username);

        List<Sense> senses = findSenses(reviewId);
        Sense sense = new Sense(reviewId);
        sense.setOrigin(SenseOrigin.MANUAL);

        applySenseChanges(sense, request, senses);
        senses.add(senseRepository.save(sense));
        return toResponses(senses);
    }

    @Transactional
    public List<SenseResponse> update(UUID reviewId, UUID senseId, SaveSenseRequest request, String username) {
        // Lock the review; requires status IN_PROGRESS, stage DRAFTING, a known type and an edit lock that allows the user.
        Review review = reviewAccessService.getAndLockReview(reviewId);
        reviewAccessService.requireCanEditDraft(review, username);

        List<Sense> senses = findSenses(reviewId);
        Sense sense = requireSense(senseId, senses);
        if (sense.getExistingSenseId() != null) {
            throw new ConflictException("Esošas Tēzaura nozīmes datus labo Tēzaura redaktorā.");
        }

        applySenseChanges(sense, request, senses);
        return toResponses(senses);
    }

    @Transactional
    public List<SenseResponse> delete(UUID reviewId, UUID senseId, String username) {
        // Lock the review; requires status IN_PROGRESS, stage DRAFTING, a known type and an edit lock that allows the user.
        Review review = reviewAccessService.getAndLockReview(reviewId);
        reviewAccessService.requireCanEditDraft(review, username);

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
    public List<SenseResponse> merge(UUID reviewId, UUID sourceSenseId, UUID targetSenseId, String username) {
        // Lock the review; requires status IN_PROGRESS, stage DRAFTING, a known type and an edit lock that allows the user.
        Review review = reviewAccessService.getAndLockReview(reviewId);
        reviewAccessService.requireCanEditDraft(review, username);

        List<Sense> senses = findSenses(reviewId);
        Sense source = requireSense(sourceSenseId, senses);
        Sense target = requireSense(targetSenseId, senses);
        if (source.getId().equals(target.getId())) {
            throw new ConflictException("Nozīmi nevar apvienot pašu ar sevi.");
        }
        if (source.getExistingSenseId() != null) {
            throw new ConflictException("Esošu Tēzaura nozīmi šeit nevar apvienot ar citu nozīmi.");
        }

        if (senses.stream().anyMatch(sense -> sourceSenseId.equals(sense.getParentSenseId()))) {
            throw new ConflictException("Pirms nozīmes apvienošanas pārvietojiet vai dzēsiet tās apakšnozīmes.");
        }

        // Moving an example removes it from the source list, so iterate over a copy.
        List.copyOf(source.getExamples()).forEach(example -> ExampleService.assignToSense(example, target));
        senseRepository.delete(source);
        senses.remove(source);
        renumberSiblings(senses, source.getParentSenseId());

        return toResponses(senses);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public String moveToReview(UUID reviewId, UUID senseId, UUID targetReviewId) {
        // No access check: the calling service has already locked and checked the review.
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
        exampleService.moveSenseExamplesToReview(senseId, targetReviewId);
        sense.setReviewId(targetReviewId);
        sense.setParentSenseId(null);
        sense.setApproved(false);
        sense.setOrderNo(null);
        return sense.getGloss(); // for the history
    }

    // Swaps two adjacent approved draft senses under the same parent.
    @Transactional
    public List<SenseResponse> move(UUID reviewId, UUID senseId, UUID adjacentSenseId, String username) {
        // Lock the review; requires status IN_PROGRESS, stage DRAFTING, a known type and an edit lock that allows the user.
        Review review = reviewAccessService.getAndLockReview(reviewId);
        reviewAccessService.requireCanEditDraft(review, username);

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

    private void applySenseChanges(Sense sense, SaveSenseRequest request, List<Sense> senses) {
        if (request.gloss().isBlank()) {
            throw new ConflictException("Nozīmei jānorāda skaidrojums.");
        }
        boolean approved = request.approved() == null ? sense.isApproved() : request.approved();
        validateParent(sense.getId(), request, senses, approved);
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
        if (leavesSiblings) {
            renumberSiblings(senses, previousParentId);
        }
    }

    private void validateParent(UUID senseId, SaveSenseRequest request, List<Sense> senses, boolean approved) {
        if (senseId.equals(request.parentSenseId())) {
            throw new ConflictException("Nozīmi nevar pakārtot pašai sev.");
        }
        if (request.parentSenseId() == null) return;

        Sense parent = requireSense(request.parentSenseId(), senses);
        if (parent.getParentSenseId() != null) {
            throw new ConflictException("Apakšnozīmi var pakārtot tikai pamatnozīmei. Atļauti divi nozīmju līmeņi.");
        }
        if (approved && !parent.isApprovedDraft() && parent.getExistingSenseId() == null) {
            throw new ConflictException("Vispirms apstipriniet pamatnozīmi.");
        }
        if (senses.stream().anyMatch(child -> senseId.equals(child.getParentSenseId()))) {
            throw new ConflictException("Pamatnozīmi ar apakšnozīmēm nevar pārvērst par apakšnozīmi.");
        }
    }

    @Transactional
    public SenseResponse saveGeneratedDefinition(UUID reviewId, UUID senseId, String definition, String username) {
        // Lock the review; requires status IN_PROGRESS, stage DRAFTING, a known type and an edit lock that allows the user.
        Review review = reviewAccessService.getAndLockReview(reviewId);
        reviewAccessService.requireCanEditDraft(review, username);

        Sense sense = senseRepository.findByIdAndReviewId(senseId, reviewId)
                .orElseThrow(() -> new NotFoundException("Nozīme netika atrasta."));
        sense.setGeneratedDefinition(definition);
        return SenseResponse.from(sense);
    }

    @Transactional
    public List<SenseResponse> applyClusteringResults(UUID reviewId, List<SenseCluster> senseClusters,
            List<UnassignedExamples> unassignedExamples, String username) {
        // Lock the review; requires status IN_PROGRESS, stage DRAFTING, a known type and an edit lock that allows the user.
        Review review = reviewAccessService.getAndLockReview(reviewId);
        reviewAccessService.requireCanEditDraft(review, username);

        List<Sense> senses = findSenses(reviewId);
        Map<UUID, Sense> savedSensesById = new HashMap<>();
        senses.forEach(sense -> savedSensesById.put(sense.getId(), sense));

        Map<UUID, Example> examplesById = new HashMap<>();
        exampleService.findForReview(reviewId)
                .forEach(example -> examplesById.put(example.getId(), example));

        // Check the whole result first, so a stale one changes nothing.
        Set<UUID> reportedExampleIds = new HashSet<>();
        for (SenseCluster cluster : senseClusters) {
            if (cluster.senseId() != null && !savedSensesById.containsKey(cluster.senseId())) {
                // Changes had been done between model call and this transaction.
                throw new ConflictException("Nozīme vairs nav pieejama. Atkārtojiet klāsterēšanu.");
            }
            validateClusteringExamples(cluster.exampleIds(), examplesById, reportedExampleIds);
        }

        // The model groups unassigned examples by reason.
        for (UnassignedExamples unassigned : unassignedExamples) {
            validateClusteringExamples(unassigned.exampleIds(), examplesById, reportedExampleIds);
        }

        for (SenseCluster cluster : senseClusters) {
            Sense targetSense = savedSensesById.get(cluster.senseId());

            // A cluster without a sense id is a new sense proposed by the model.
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

        // Examples the model could not place keep its code and reason.
        for (UnassignedExamples unassigned : unassignedExamples) {
            for (UUID exampleId : unassigned.exampleIds()) {
                examplesById.get(exampleId).setModelNoise(unassigned.code(), unassigned.reason());
            }
        }

        return toResponses(senses);
    }

    // Each example must still exist, be unapproved and appear only once in the result.
    private void validateClusteringExamples(List<UUID> exampleIds, Map<UUID, Example> examplesById,
            Set<UUID> reportedExampleIds) {
        for (UUID exampleId : exampleIds) {
            Example example = examplesById.get(exampleId);
            if (example == null || example.isApproved() || !reportedExampleIds.add(exampleId)) {
                // Changes had been done between model call and this transaction.
                throw new ConflictException("Piemēri vairs nepieder šim perēklim. Atkārtojiet klāsterēšanu.");
            }
        }
    }

    // Copies the chosen entry's dictionary senses into the draft once, keeping their tree and order.
    private void copyDictionarySenses(Review review, List<Sense> senses) {
        if (review.getMatchedEntryId() == null
                || senses.stream().anyMatch(sense -> sense.getExistingSenseId() != null)) return;

        var dictionarySenses = tezaursService.listSensesForEntry(review.getMatchedEntryId());
        Map<Integer, Sense> copies = new LinkedHashMap<>();
        for (var dictionarySense : dictionarySenses) {
            copies.put(dictionarySense.id(), new Sense(UUID.randomUUID(), review.getId(), dictionarySense.gloss(),
                    dictionarySense.id(), dictionarySense.orderNo()));
        }
        for (var dictionarySense : dictionarySenses) {
            Sense parent = copies.get(dictionarySense.parentSenseId());
            copies.get(dictionarySense.id()).setParentSenseId(parent == null ? null : parent.getId());
        }

        // The save order is unknown, so allow DEFERRABLE in schema check.
        copies.values().forEach(copy -> senses.add(senseRepository.save(copy)));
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

    public boolean hasApprovedDraft(UUID reviewId) {
        return findSenses(reviewId).stream().anyMatch(Sense::isApprovedDraft);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void deleteSensesForReview(UUID reviewId) {
        // No access check: the calling service has already locked and checked the review.
        senseRepository.deleteAll(findSenses(reviewId));
    }

    private List<Sense> findSenses(UUID reviewId) {
        return new ArrayList<>(senseRepository.findAllByReviewIdOrderByCreatedAtAscIdAsc(reviewId));
    }

    private Sense requireSense(UUID senseId, List<Sense> senses) {
        return senses.stream().filter(sense -> sense.getId().equals(senseId)).findFirst()
                .orElseThrow(() -> new ConflictException("Nozīme nepieder šim perēklim."));
    }
}
