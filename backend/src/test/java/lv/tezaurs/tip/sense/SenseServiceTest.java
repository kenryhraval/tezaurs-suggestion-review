package lv.tezaurs.tip.sense.service;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import lv.tezaurs.tip.auth.service.CurrentUserService;
import lv.tezaurs.tip.common.error.ConflictException;
import lv.tezaurs.tip.example.dto.SaveExampleRequest;
import lv.tezaurs.tip.example.entity.Example;
import lv.tezaurs.tip.example.entity.ExampleSource;
import lv.tezaurs.tip.example.repository.ExampleRepository;
import lv.tezaurs.tip.review.entity.Review;
import lv.tezaurs.tip.review.entity.ReviewStage;
import lv.tezaurs.tip.review.entity.ReviewStatus;
import lv.tezaurs.tip.review.entity.ReviewSuggestion;
import lv.tezaurs.tip.review.entity.ReviewType;
import lv.tezaurs.tip.review.repository.ReviewRepository;
import lv.tezaurs.tip.review.service.ReviewEditService;
import lv.tezaurs.tip.example.service.ExampleService;
import lv.tezaurs.tip.sense.dto.SaveSenseRequest;
import lv.tezaurs.tip.sense.dto.SenseCluster;
import lv.tezaurs.tip.sense.dto.SenseResponse;
import lv.tezaurs.tip.sense.dto.UnassignedExamples;
import lv.tezaurs.tip.sense.entity.Sense;
import lv.tezaurs.tip.sense.repository.SenseRepository;
import lv.tezaurs.tip.suggestion.entity.IncubatorSuggestion;
import lv.tezaurs.tip.tezaurs.entity.TezaursSense;
import lv.tezaurs.tip.tezaurs.repository.TezaursSenseRepository;
import lv.tezaurs.tip.tezaurs.service.TezaursFlagService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

class SenseServiceTest {
    private final SenseRepository senses = mock(SenseRepository.class);
    private final ReviewRepository reviews = mock(ReviewRepository.class);
    private final TezaursSenseRepository tezaursSenses = mock(TezaursSenseRepository.class);
    private final TezaursFlagService flags = mock(TezaursFlagService.class);
    private final ExampleRepository examples = mock(ExampleRepository.class);
    private final SenseService service = new SenseService(senses, tezaursSenses, flags, examples,
            new ReviewEditService(reviews, new CurrentUserService()));
    private final List<Sense> saved = new ArrayList<>();
    private final Review review = new Review("vārds", ReviewStatus.IN_PROGRESS, "review01");

    @BeforeEach
    void setUpSenseRepositories() {
        review.setType(ReviewType.SENSE);
        review.setStage(ReviewStage.DRAFTING);
        review.setMatchedEntryId(42);
        when(reviews.findById(review.getId())).thenReturn(Optional.of(review));
        when(reviews.findLockedById(review.getId())).thenReturn(Optional.of(review));
        when(senses.findAllByReviewIdOrderByCreatedAtAscIdAsc(review.getId())).thenReturn(saved);
        when(senses.save(any(Sense.class))).thenAnswer(call -> {
            Sense sense = call.getArgument(0);
            if (!saved.contains(sense)) saved.add(sense);
            return sense;
        });
    }

    @Test
    void savingAGeneratedDefinitionPreservesTheDictionaryGloss() {
        Sense sense = addSavedSense("Tēzaura skaidrojums", false, 300);

        var response = service.saveGeneratedDefinition(review.getId(), 42, sense.getId(), "Jaunais ieteikums", "editor");

        assertThat(response.gloss()).isEqualTo("Tēzaura skaidrojums");
        assertThat(response.generatedDefinition()).isEqualTo("Jaunais ieteikums");
    }

    @Test
    void rejectsGeneratedDefinitionsForAChangedMatchingEntry() {
        Sense local = addSavedSense("Original", false, null);
        assertThatThrownBy(() -> service.saveGeneratedDefinition(review.getId(), 99, local.getId(), "New", "editor"))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    void createsDistinctSubmittedDefinitionsOnceWithoutOverwritingEdits() {
        new ReviewSuggestion(new IncubatorSuggestion(2, "vārds", "Otra nozīme"), review);
        new ReviewSuggestion(new IncubatorSuggestion(1, "vārds", " Pirmā nozīme "), review);
        new ReviewSuggestion(new IncubatorSuggestion(3, "vārds", "Pirmā nozīme"), review);
        new ReviewSuggestion(new IncubatorSuggestion(4, "vārds", " "), review);

        service.initializeDraftSenses(review.getId(), "editor");

        assertThat(saved).extracting(Sense::getGloss).containsExactly("Pirmā nozīme", "Otra nozīme");
        assertThat(saved).allSatisfy(sense -> {
            assertThat(sense.isApproved()).isFalse();
            assertThat(sense.getExistingSenseId()).isNull();
        });
        saved.getFirst().setGloss("Redaktora labojums");
        service.initializeDraftSenses(review.getId(), "editor");
        assertThat(saved).extracting(Sense::getGloss).containsExactly("Redaktora labojums", "Otra nozīme");
    }

    @Test
    void doesNotInventAnInitialDefinitionWhenNoneWasSubmitted() {
        new ReviewSuggestion(new IncubatorSuggestion(1, "vārds", " "), review);
        service.initializeDraftSenses(review.getId(), "editor");
        assertThat(saved).isEmpty();
    }

    @Test
    void movesOnlyAmongApprovedSenses() {
        Sense first = addSavedSense("First", true, null);
        Sense candidate = addSavedSense("Candidate", false, null);
        Sense second = addSavedSense("Second", true, null);

        assertThatThrownBy(() -> service.move(review.getId(), first.getId(), candidate.getId(), "editor"))
                .isInstanceOf(ConflictException.class);
        assertThat(service.move(review.getId(), first.getId(), second.getId(), "editor"))
                .extracting(SenseResponse::id).containsExactly(second.getId(), first.getId(), candidate.getId());
    }

    @Test
    void createsAnUnapprovedSenseAndKeepsItVisibleAfterApproval() {
        var created = service.create(review.getId(), createSenseRequest(" Meaning ", null, null), "editor").getFirst();
        assertThat(created.gloss()).isEqualTo("Meaning");
        assertThat(created.approved()).isFalse();
        assertThat(created.flags()).isEmpty();

        var approved = service.update(review.getId(), created.id(), createSenseRequest("Meaning", null, true), "editor").getFirst();
        assertThat(approved.approved()).isTrue();
        assertThat(service.findAllForReview(review.getId())).singleElement()
                .satisfies(sense -> assertThat(sense.id()).isEqualTo(created.id()));
    }

    @Test
    void approvingAParentLeavesItsChildUnapproved() {
        Sense parent = addSavedSense("Parent", false, null);
        Sense child = addSavedSense("Child", false, null);
        child.setParentSenseId(parent.getId());

        service.update(review.getId(), parent.getId(), createSenseRequest("Parent", null, true), "editor");

        assertThat(parent.isApproved()).isTrue();
        assertThat(child.isApproved()).isFalse();
        assertThat(child.getParentSenseId()).isEqualTo(parent.getId());
    }

    @Test
    void descriptionAndApprovalChangesPreserveFlagsAndExampleAssignments() {
        Sense sense = addSavedSense("Meaning", false, null);
        sense.setFlags(Map.of("Lietojums", List.of("Sarunvaloda")));
        Example example = createExternalExample();
        ExampleService.assignToSense(example, sense);

        var edited = service.update(review.getId(), sense.getId(), createSenseRequest("Edited", null, true), "editor").getFirst();

        assertThat(edited.flags()).containsEntry("Lietojums", List.of("Sarunvaloda"));
        assertThat(example.getSense()).isSameAs(sense);
        assertThat(service.findAllForReview(review.getId())).hasSize(1);
        verifyNoInteractions(flags);
    }

    @Test
    void readingSensesDoesNotInitializeReferencesOrLockTheReview() {
        assertThat(service.findAllForReview(review.getId())).isEmpty();

        verify(reviews, never()).findLockedById(any());
        verify(senses, never()).save(any());
        verifyNoInteractions(tezaursSenses);
    }

    @Test
    void createsExistingReferenceCardsOnlyOnceAndProtectsTheirDictionaryContent() {
        TezaursSense existing = mock(TezaursSense.class);
        when(existing.getId()).thenReturn(300);
        when(existing.getParentSenseId()).thenReturn(null);
        when(existing.getGloss()).thenReturn("Dictionary definition");
        when(tezaursSenses.findOrderedByEntryId(42)).thenReturn(List.of(existing));

        service.initializeDraftSenses(review.getId(), "editor");
        var first = service.findAllForReview(review.getId());
        service.initializeDraftSenses(review.getId(), "editor");
        var second = service.findAllForReview(review.getId());

        assertThat(first).singleElement().satisfies(sense -> {
            assertThat(sense.existingSenseId()).isEqualTo(300);
            assertThat(sense.gloss()).isEqualTo("Dictionary definition");
        });
        assertThat(second.getFirst().id()).isEqualTo(first.getFirst().id());
        assertThat(saved).hasSize(1);
        assertThatThrownBy(() -> service.update(review.getId(), first.getFirst().id(), createSenseRequest("Changed", null, true), "editor"))
                .isInstanceOf(ConflictException.class);
        assertThatThrownBy(() -> service.delete(review.getId(), first.getFirst().id(), "editor")).isInstanceOf(ConflictException.class);
        verify(tezaursSenses, never()).save(any());
    }

    @Test
    void numbersDraftSensesWithinTheirParent() {
        Sense existingRoot = addSavedSense("Existing", false, 7);
        Sense first = addSavedSense("First", true, null);
        Sense second = addSavedSense("Second", true, null);

        service.update(review.getId(), first.getId(), createSenseRequest("First", null, false), "editor");
        assertThat(first.getOrderNo()).isNull();
        assertThat(second.getOrderNo()).isEqualTo(2);

        service.update(review.getId(), second.getId(), createSenseRequest("Second", existingRoot.getId(), true), "editor");
        assertThat(second.getOrderNo()).isEqualTo(1);
    }

    @Test
    void movingASenseToAnotherReviewTakesItsExamplesAndClosesTheGap() {
        Sense moved = addSavedSense("Homonym", true, null);
        Sense remaining = addSavedSense("Remaining", true, null);
        UUID target = UUID.randomUUID();

        assertThat(service.moveToReview(review.getId(), moved.getId(), target)).isEqualTo("Homonym");

        assertThat(remaining.getOrderNo()).isEqualTo(1);
        verify(examples).moveSenseExamplesToReview(moved.getId(), target);
        verify(senses).moveToReview(moved.getId(), target);
    }

    @Test
    void savesClusteringResults() {
        Example assigned = createExternalExample();
        Example unassigned = createExternalExample();
        when(examples.findForReview(review.getId()))
                .thenReturn(List.of(assigned, unassigned));

        service.applyClusteringResults(review.getId(), 42,
                List.of(new SenseCluster("New sense", null, List.of(assigned.getId()))),
                List.of(new UnassignedExamples("UNK", "Nepietiek konteksta", List.of(unassigned.getId()))), "editor");

        assertThat(assigned.getSense().getGloss()).isEqualTo("New sense");
        assertThat(unassigned.getModelNoiseCode()).isEqualTo("UNK");
    }

    @Test
    void includesExistingDictionaryParentsInTheResearchHierarchy() {
        TezaursSense root = mock(TezaursSense.class);
        when(root.getId()).thenReturn(300);
        when(root.getParentSenseId()).thenReturn(null);
        when(root.getGloss()).thenReturn("Parent");
        TezaursSense child = mock(TezaursSense.class);
        when(child.getId()).thenReturn(301);
        when(child.getParentSenseId()).thenReturn(300);
        when(child.getGloss()).thenReturn("Child");
        when(tezaursSenses.findOrderedByEntryId(42)).thenReturn(List.of(root, child));

        service.initializeDraftSenses(review.getId(), "editor");
        var result = service.findAllForReview(review.getId());

        assertThat(result.getLast().parentSenseId()).isEqualTo(result.getFirst().id());
        assertThat(result.getFirst().parentSenseId()).isNull();
    }

    @Test
    void clusteringCannotMoveAnExampleApprovedWhileTheModelWasRunning() {
        Sense sense = addSavedSense("Human meaning", true, null);
        Example example = createExternalExample();
        ExampleService.assignToSense(example, sense);
        example.setApproved(true);
        when(examples.findForReview(review.getId())).thenReturn(List.of(example));

        assertThatThrownBy(() -> service.applyClusteringResults(review.getId(), 42, List.of(
                new SenseCluster("AI meaning", null, List.of(example.getId()))), List.of(), "editor"))
                .isInstanceOf(ConflictException.class);
        assertThat(example.getSense()).isSameAs(sense);
        assertThat(example.isApproved()).isTrue();
    }

    @Test
    void clusteringValidatesAllExamplesBeforeMovingAnyAndRejectsOtherEntryBranches() {
        Sense original = addSavedSense("Original", true, null);
        Example example = createExternalExample();
        ExampleService.assignToSense(example, original);
        when(examples.findForReview(review.getId())).thenReturn(List.of(example));

        assertThatThrownBy(() -> service.applyClusteringResults(review.getId(), 42, List.of(
                new SenseCluster("First", null, List.of(example.getId())),
                new SenseCluster("Invalid", null, List.of(UUID.randomUUID()))), List.of(), "editor"))
                .isInstanceOf(ConflictException.class);
        assertThat(example.getSense()).isSameAs(original);
        assertThat(saved).containsExactly(original);

        assertThatThrownBy(() -> service.applyClusteringResults(review.getId(), 99, List.of(), List.of(), "editor"))
                .isInstanceOf(ConflictException.class);
        assertThatThrownBy(() -> service.applyClusteringResults(review.getId(), 42, List.of(
                new SenseCluster("First", null, List.of(example.getId(), example.getId()))), List.of(), "editor"))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    void enforcesTwoLevelsAndPreventsSelfParentingOrMovingParentsUnderOtherSenses() {
        Sense root = addSavedSense("Root", true, null);
        Sense child = addSavedSense("Child", true, null);
        child.setParentSenseId(root.getId());
        Sense anotherRoot = addSavedSense("Other root", true, null);

        assertThatThrownBy(() -> service.create(review.getId(), createSenseRequest("Grandchild", child.getId(), false), "editor"))
                .isInstanceOf(ConflictException.class);
        assertThatThrownBy(() -> service.update(review.getId(), root.getId(), createSenseRequest("Root", anotherRoot.getId(), true), "editor"))
                .isInstanceOf(ConflictException.class);
        assertThatThrownBy(() -> service.update(review.getId(), root.getId(), createSenseRequest("Root", root.getId(), true), "editor"))
                .isInstanceOf(ConflictException.class);
        assertThatThrownBy(() -> service.update(review.getId(), root.getId(), createSenseRequest("Root", null, false), "editor"))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    void existingParentsMustBeRootsAndApprovedChildrenNeedAnApprovedParent() {
        Sense dictionaryRoot = addSavedSense("Dictionary root", false, 7);
        Sense dictionaryChild = addSavedSense("Dictionary child", false, 8);
        dictionaryChild.setParentSenseId(dictionaryRoot.getId());
        assertThat(service.create(review.getId(), createSenseRequest("Child", dictionaryRoot.getId(), true), "editor"))
                .filteredOn(sense -> sense.existingSenseId() == null).singleElement()
                .extracting(SenseResponse::parentSenseId).isEqualTo(dictionaryRoot.getId());
        assertThatThrownBy(() -> service.create(review.getId(), createSenseRequest("Grandchild", dictionaryChild.getId(), true), "editor"))
                .isInstanceOf(ConflictException.class);
        Sense unapproved = addSavedSense("Unapproved", false, null);
        assertThatThrownBy(() -> service.create(review.getId(), createSenseRequest("Child", unapproved.getId(), true), "editor"))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    void mergingKeepsTargetDataAndExamplesAndMovesSourceExamplesAndSubsenses() {
        Sense source = addSavedSense("Discarded wording", true, null);
        Sense target = addSavedSense("Target wording", true, null);
        target.setFlags(Map.of("Piezīmes", "Target flags"));
        Sense child = addSavedSense("Child wording", true, null);
        child.setParentSenseId(source.getId());
        Example moved = createExternalExample();
        ExampleService.assignToSense(moved, source);
        moved.setApproved(true);
        Example retained = createExternalExample();
        ExampleService.assignToSense(retained, target);
        retained.setApproved(true);

        var merged = service.merge(review.getId(), source.getId(), target.getId(), "editor").stream()
                .filter(sense -> sense.id().equals(target.getId())).findFirst().orElseThrow();

        assertThat(merged.id()).isEqualTo(target.getId());
        assertThat(merged.gloss()).isEqualTo("Target wording");
        assertThat(merged.flags()).containsEntry("Piezīmes", "Target flags");
        assertThat(merged.approved()).isTrue();
        assertThat(moved.getSense()).isSameAs(target);
        assertThat(retained.getSense()).isSameAs(target);
        assertThat(moved.isApproved()).isFalse();
        assertThat(retained.isApproved()).isTrue();
        assertThat(child.getParentSenseId()).isEqualTo(target.getId());
        assertThat(child.isApproved()).isTrue();
        verify(senses).delete(source);
    }

    @Test
    void mergingProtectsExistingSensesReviewBoundariesAndTwoLevelStructure() {
        Sense source = addSavedSense("Source", false, null);
        Sense child = addSavedSense("Child", true, null);
        child.setParentSenseId(source.getId());
        Sense target = addSavedSense("Target", false, null);
        Sense existing = addSavedSense("Dictionary wording", false, 300);

        assertThatThrownBy(() -> service.merge(review.getId(), source.getId(), source.getId(), "editor")).isInstanceOf(ConflictException.class);
        assertThatThrownBy(() -> service.merge(review.getId(), source.getId(), UUID.randomUUID(), "editor")).isInstanceOf(ConflictException.class);
        assertThatThrownBy(() -> service.merge(review.getId(), existing.getId(), target.getId(), "editor")).isInstanceOf(ConflictException.class);
        assertThatThrownBy(() -> service.merge(review.getId(), source.getId(), child.getId(), "editor")).isInstanceOf(ConflictException.class);
        assertThatThrownBy(() -> service.merge(review.getId(), source.getId(), target.getId(), "editor")).isInstanceOf(ConflictException.class);
        assertThat(child.getParentSenseId()).isEqualTo(source.getId());
        verify(senses, never()).delete(any());
    }

    @Test
    void mergingIntoAnExistingRootPreservesDictionaryTextAndReparentsDraftChildren() {
        Sense source = addSavedSense("Source", false, null);
        Sense child = addSavedSense("Child", false, null);
        child.setParentSenseId(source.getId());
        Sense target = addSavedSense("Dictionary wording", false, 300);

        service.merge(review.getId(), source.getId(), target.getId(), "editor");

        assertThat(child.getParentSenseId()).isEqualTo(target.getId());
        assertThat(target.getGloss()).isEqualTo("Dictionary wording");
        verify(tezaursSenses, never()).save(any());
    }

    @Test
    void deletingASenseReleasesExamplesButDoesNotDeleteThem() {
        Sense sense = addSavedSense("Meaning", false, null);
        Example example = createExternalExample();
        ExampleService.assignToSense(example, sense);
        example.setApproved(true);
        service.delete(review.getId(), sense.getId(), "editor");
        assertThat(example.getSense()).isNull();
        assertThat(example.isApproved()).isFalse();
        verify(senses).delete(sense);
        verify(examples, never()).delete(any());
    }

    @Test
    void newEntrySensesCanBeCreatedBeforeUsageConfirmationButApprovalCannot() {
        review.setType(ReviewType.ENTRY);
        review.setStage(ReviewStage.CHECKING_USAGE);
        review.setMatchedEntryId(null);
        var created = service.create(review.getId(), createSenseRequest("Meaning", null, null), "editor").getFirst();
        assertThat(created.approved()).isFalse();
        assertThatThrownBy(() -> service.create(review.getId(), createSenseRequest("Meaning", null, true), "editor"))
                .isInstanceOf(ConflictException.class);
        review.setStage(ReviewStage.DRAFTING);
        assertThat(service.create(review.getId(), createSenseRequest("Meaning", null, true), "editor"))
                .anyMatch(SenseResponse::approved);
    }

    @ParameterizedTest
    @EnumSource(value = ReviewStatus.class, names = "IN_PROGRESS", mode = EnumSource.Mode.EXCLUDE)
    void writesRequireInProgressAndReadsDoNotCreateReferencesInClosedReviews(ReviewStatus status) {
        review.setStatus(status);
        assertThatThrownBy(() -> service.create(review.getId(), createSenseRequest("Meaning", null, null), "editor")).isInstanceOf(ConflictException.class);
        assertThatThrownBy(() -> service.update(review.getId(), UUID.randomUUID(), createSenseRequest("Changed", null, true), "editor")).isInstanceOf(ConflictException.class);
        assertThatThrownBy(() -> service.delete(review.getId(), UUID.randomUUID(), "editor")).isInstanceOf(ConflictException.class);
        assertThatThrownBy(() -> service.merge(review.getId(), UUID.randomUUID(), UUID.randomUUID(), "editor")).isInstanceOf(ConflictException.class);
        assertThatThrownBy(() -> service.applyClusteringResults(review.getId(), 42, List.of(), List.of(), "editor")).isInstanceOf(ConflictException.class);
        service.findAllForReview(review.getId());
        verify(senses, never()).save(any());
        verifyNoInteractions(tezaursSenses);
    }

    private Sense addSavedSense(String gloss, boolean approved, Integer existingId) {
        Integer orderNo = approved || existingId != null
                ? (int) saved.stream().filter(other -> other.getOrderNo() != null).count() + 1 : null;
        Sense sense = new Sense(UUID.randomUUID(), review.getId(), gloss, existingId, orderNo);
        sense.setApproved(approved);
        saved.add(sense);
        return sense;
    }

    private Example createExternalExample() {
        return ExampleService.createExample(review.getId(), new SaveExampleRequest(ExampleSource.EXTERNAL, null, null,
                "vārds", "Example", "https://example.com", null, null, null, null), "reviewer");
    }

    private SaveSenseRequest createSenseRequest(String gloss, UUID parentSenseId, Boolean approved) {
        return new SaveSenseRequest(gloss, parentSenseId, null, approved);
    }
}
