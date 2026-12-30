package lv.tezaurs.tip.sense.service;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lv.tezaurs.tip.common.error.ConflictException;
import lv.tezaurs.tip.example.dto.SaveExampleRequest;
import lv.tezaurs.tip.example.entity.Example;
import lv.tezaurs.tip.example.entity.ExampleSource;
import lv.tezaurs.tip.review.entity.Review;
import lv.tezaurs.tip.review.entity.ReviewStage;
import lv.tezaurs.tip.review.entity.ReviewStatus;
import lv.tezaurs.tip.review.entity.ReviewSuggestion;
import lv.tezaurs.tip.review.entity.ReviewType;
import lv.tezaurs.tip.review.repository.ReviewRepository;
import lv.tezaurs.tip.review.service.ReviewAccessService;
import lv.tezaurs.tip.example.service.ExampleService;
import lv.tezaurs.tip.sense.dto.SaveSenseRequest;
import lv.tezaurs.tip.sense.dto.SenseCluster;
import lv.tezaurs.tip.sense.dto.SenseResponse;
import lv.tezaurs.tip.sense.dto.UnassignedExamples;
import lv.tezaurs.tip.sense.entity.Sense;
import lv.tezaurs.tip.sense.repository.SenseRepository;
import lv.tezaurs.tip.suggestion.entity.IncubatorSuggestion;
import lv.tezaurs.tip.tezaurs.dto.TezaursSenseResponse;
import lv.tezaurs.tip.tezaurs.service.TezaursService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class SenseServiceTest {
    private static final String EDITOR_USERNAME = "editor";

    private final SenseRepository senses = mock(SenseRepository.class);
    private final ReviewRepository reviews = mock(ReviewRepository.class);
    private final TezaursService tezaursSenses = mock(TezaursService.class);
    private final ExampleService examples = mock(ExampleService.class);
    private final SenseService service = new SenseService(senses, tezaursSenses, examples,
            new ReviewAccessService(reviews));
    private final List<Sense> saved = new ArrayList<>();
    private final Review review = new Review("vārds", ReviewStatus.IN_PROGRESS, "review01");

    // A new sense perēklis (entry 42) in progress at the drafting stage. The mocked repository keeps saved senses
    // in `saved`.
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
    void requiresAnApprovedNewSenseForTheDraft() {
        addSavedSense("Priekšlikums", false, null);
        addSavedSense("Esoša nozīme", true, 7);

        assertThat(service.hasApprovedDraft(review.getId())).isFalse();
        addSavedSense("Jauna nozīme", true, null);
        assertThat(service.hasApprovedDraft(review.getId())).isTrue();
    }

    @Test
    void createsDistinctSubmittedDefinitionsOnceWithoutOverwritingEdits() {
        new ReviewSuggestion(new IncubatorSuggestion(2, "vārds", "Otra nozīme"), review);
        new ReviewSuggestion(new IncubatorSuggestion(1, "vārds", " Pirmā nozīme "), review);
        new ReviewSuggestion(new IncubatorSuggestion(3, "vārds", "Pirmā nozīme"), review);
        new ReviewSuggestion(new IncubatorSuggestion(4, "vārds", " "), review);

        service.initializeDraftSenses(review.getId(), EDITOR_USERNAME);

        assertThat(saved).extracting(Sense::getGloss).containsExactlyInAnyOrder("Pirmā nozīme", "Otra nozīme");
        assertThat(saved).allSatisfy(sense -> {
            assertThat(sense.isApproved()).isFalse();
            assertThat(sense.getExistingSenseId()).isNull();
        });

        // Running it again keeps the editor's changes
        saved.stream().filter(sense -> sense.getGloss().equals("Pirmā nozīme")).findFirst().orElseThrow()
                .setGloss("Redaktora labojums");
        service.initializeDraftSenses(review.getId(), EDITOR_USERNAME);
        assertThat(saved).extracting(Sense::getGloss).containsExactlyInAnyOrder("Redaktora labojums", "Otra nozīme");
    }

    @Test
    void doesNotInventAnInitialDefinitionWhenNoneWasSubmitted() {
        new ReviewSuggestion(new IncubatorSuggestion(1, "vārds", " "), review);
        service.initializeDraftSenses(review.getId(), EDITOR_USERNAME);
        assertThat(saved).isEmpty();
    }

    @Test
    void movesOnlyAmongApprovedSenses() {
        Sense first = addSavedSense("First", true, null);
        Sense candidate = addSavedSense("Candidate", false, null);
        Sense second = addSavedSense("Second", true, null);

        assertThatThrownBy(() -> service.move(review.getId(), first.getId(), candidate.getId(), EDITOR_USERNAME))
                .isInstanceOf(ConflictException.class);
        assertThat(service.move(review.getId(), first.getId(), second.getId(), EDITOR_USERNAME))
                .extracting(SenseResponse::id).containsExactly(second.getId(), first.getId(), candidate.getId());
    }

    @Test
    void createsAnUnapprovedSenseAndKeepsItVisibleAfterApproval() {
        var created = service.create(review.getId(), createSenseRequest(" Meaning ", null, null), EDITOR_USERNAME).getFirst();
        assertThat(created.gloss()).isEqualTo("Meaning");
        assertThat(created.approved()).isFalse();

        var approved = service.update(review.getId(), created.id(), createSenseRequest("Meaning", null, true), EDITOR_USERNAME).getFirst();
        assertThat(approved.approved()).isTrue();
        assertThat(service.findAllForReview(review.getId())).singleElement()
                .satisfies(sense -> assertThat(sense.id()).isEqualTo(created.id()));
    }

    @Test
    void approvingAParentLeavesItsChildUnapproved() {
        Sense parent = addSavedSense("Parent", false, null);
        Sense child = addSavedSense("Child", false, null);
        child.setParentSenseId(parent.getId());

        service.update(review.getId(), parent.getId(), createSenseRequest("Parent", null, true), EDITOR_USERNAME);

        assertThat(parent.isApproved()).isTrue();
        assertThat(child.isApproved()).isFalse();
        assertThat(child.getParentSenseId()).isEqualTo(parent.getId());
    }

    @Test
    void descriptionAndApprovalChangesPreserveExampleAssignments() {
        Sense sense = addSavedSense("Meaning", false, null);
        Example example = createExternalExample();
        ExampleService.assignToSense(example, sense);

        service.update(review.getId(), sense.getId(), createSenseRequest("Edited", null, true), EDITOR_USERNAME);

        assertThat(example.getSense()).isSameAs(sense);
        assertThat(service.findAllForReview(review.getId())).hasSize(1);
    }

    @Test
    void readingSensesDoesNotInitializeReferencesOrLockTheReview() {
        assertThat(service.findAllForReview(review.getId())).isEmpty();

        verify(reviews, never()).findLockedById(any());
        verify(senses, never()).save(any());
        verifyNoInteractions(tezaursSenses);
    }

    @Test
    void createsDictionarySenseCardsOnlyOnce() {
        when(tezaursSenses.listSensesForEntry(42)).thenReturn(List.of(new TezaursSenseResponse(300, null, "Dictionary definition", null)));

        service.initializeDraftSenses(review.getId(), EDITOR_USERNAME);
        service.initializeDraftSenses(review.getId(), EDITOR_USERNAME);

        assertThat(saved).singleElement().satisfies(sense -> {
            assertThat(sense.getExistingSenseId()).isEqualTo(300);
            assertThat(sense.getGloss()).isEqualTo("Dictionary definition");
        });
    }

    @Test
    void dictionarySensesCannotBeEditedOrDeleted() {
        Sense dictionarySense = addSavedSense("Dictionary definition", false, 300);
        UUID reviewId = review.getId();
        UUID senseId = dictionarySense.getId();
        var changed = createSenseRequest("Changed", null, true);

        assertThatThrownBy(() -> service.update(reviewId, senseId, changed, EDITOR_USERNAME))
                .isInstanceOf(ConflictException.class);
        assertThatThrownBy(() -> service.delete(reviewId, senseId, EDITOR_USERNAME))
                .isInstanceOf(ConflictException.class);
        assertThat(dictionarySense.getGloss()).isEqualTo("Dictionary definition");
    }

    @Test
    void numbersDraftSensesWithinTheirParent() {
        Sense existingRoot = addSavedSense("Existing", false, 7);
        Sense first = addSavedSense("First", true, null);
        Sense second = addSavedSense("Second", true, null);

        service.update(review.getId(), first.getId(), createSenseRequest("First", null, false), EDITOR_USERNAME);
        assertThat(first.getOrderNo()).isNull();
        assertThat(second.getOrderNo()).isEqualTo(2);

        service.update(review.getId(), second.getId(), createSenseRequest("Second", existingRoot.getId(), true), EDITOR_USERNAME);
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
        assertThat(moved.getReviewId()).isEqualTo(target);
        assertThat(moved.getParentSenseId()).isNull();
        assertThat(moved.isApproved()).isFalse();
        assertThat(moved.getOrderNo()).isNull();
    }

    @Test
    void savesClusteringResults() {
        Example assigned = createExternalExample();
        Example unassigned = createExternalExample();
        when(examples.findForReview(review.getId()))
                .thenReturn(List.of(assigned, unassigned));

        service.applyClusteringResults(review.getId(),
                List.of(new SenseCluster("New sense", null, List.of(assigned.getId()))),
                List.of(new UnassignedExamples("UNK", "Nepietiek konteksta", List.of(unassigned.getId()))), EDITOR_USERNAME);

        assertThat(assigned.getSense().getGloss()).isEqualTo("New sense");
        assertThat(unassigned.getModelNoiseCode()).isEqualTo("UNK");
    }

    @Test
    void includesExistingDictionaryParentsInTheResearchHierarchy() {
        when(tezaursSenses.listSensesForEntry(42)).thenReturn(List.of(
                new TezaursSenseResponse(300, null, "Parent", null),
                new TezaursSenseResponse(301, 300, "Child", null)));

        service.initializeDraftSenses(review.getId(), EDITOR_USERNAME);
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

        assertThatThrownBy(() -> service.applyClusteringResults(review.getId(), List.of(
                new SenseCluster("AI meaning", null, List.of(example.getId()))), List.of(), EDITOR_USERNAME))
                .isInstanceOf(ConflictException.class);
        assertThat(example.getSense()).isSameAs(sense);
        assertThat(example.isApproved()).isTrue();
    }

    @Test
    void rejectsInvalidClusteringResultsWithoutMovingAnything() {
        Sense original = addSavedSense("Original", true, null);
        Example example = createExternalExample();
        ExampleService.assignToSense(example, original);
        when(examples.findForReview(review.getId())).thenReturn(List.of(example));
        UUID reviewId = review.getId();
        // The second cluster names an example that is not in the perēklis
        var unknownExample = List.of(
                new SenseCluster("First", null, List.of(example.getId())),
                new SenseCluster("Invalid", null, List.of(UUID.randomUUID())));
        // The same example is placed twice
        var repeatedExample = List.of(new SenseCluster("First", null, List.of(example.getId(), example.getId())));

        assertThatThrownBy(() -> service.applyClusteringResults(reviewId, unknownExample, List.of(), EDITOR_USERNAME))
                .isInstanceOf(ConflictException.class);
        assertThatThrownBy(() -> service.applyClusteringResults(reviewId, repeatedExample, List.of(), EDITOR_USERNAME))
                .isInstanceOf(ConflictException.class);

        assertThat(example.getSense()).isSameAs(original);
        assertThat(saved).containsExactly(original);
    }

    @Test
    void rejectsInvalidSenseHierarchies() {
        Sense root = addSavedSense("Root", true, null);
        Sense child = addSavedSense("Child", true, null);
        child.setParentSenseId(root.getId());
        Sense anotherRoot = addSavedSense("Other root", true, null);
        UUID reviewId = review.getId();
        UUID rootId = root.getId();
        // A third level
        var grandchild = createSenseRequest("Grandchild", child.getId(), false);
        // A sense with subsenses under another sense
        var rootUnderAnotherRoot = createSenseRequest("Root", anotherRoot.getId(), true);
        // A sense under itself
        var rootUnderItself = createSenseRequest("Root", rootId, true);
        // An unapproved parent of an approved subsense
        var unapprovedRoot = createSenseRequest("Root", null, false);

        assertThatThrownBy(() -> service.create(reviewId, grandchild, EDITOR_USERNAME))
                .isInstanceOf(ConflictException.class);
        assertThatThrownBy(() -> service.update(reviewId, rootId, rootUnderAnotherRoot, EDITOR_USERNAME))
                .isInstanceOf(ConflictException.class);
        assertThatThrownBy(() -> service.update(reviewId, rootId, rootUnderItself, EDITOR_USERNAME))
                .isInstanceOf(ConflictException.class);
        assertThatThrownBy(() -> service.update(reviewId, rootId, unapprovedRoot, EDITOR_USERNAME))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    void aNewSenseCanBeAddedUnderADictionarySense() {
        Sense dictionaryRoot = addSavedSense("Dictionary root", false, 7);

        var result = service.create(review.getId(), createSenseRequest("Child", dictionaryRoot.getId(), true), EDITOR_USERNAME);

        assertThat(result).filteredOn(sense -> sense.existingSenseId() == null).singleElement()
                .extracting(SenseResponse::parentSenseId).isEqualTo(dictionaryRoot.getId());
    }

    @Test
    void rejectsParentsThatCannotHoldANewSense() {
        Sense dictionaryRoot = addSavedSense("Dictionary root", false, 7);
        Sense dictionaryChild = addSavedSense("Dictionary child", false, 8);
        dictionaryChild.setParentSenseId(dictionaryRoot.getId());
        Sense unapproved = addSavedSense("Unapproved", false, null);
        UUID reviewId = review.getId();
        // A dictionary subsense would make a third level
        var underDictionaryChild = createSenseRequest("Grandchild", dictionaryChild.getId(), true);
        // An approved sense needs an approved parent
        var underUnapproved = createSenseRequest("Child", unapproved.getId(), true);

        assertThatThrownBy(() -> service.create(reviewId, underDictionaryChild, EDITOR_USERNAME))
                .isInstanceOf(ConflictException.class);
        assertThatThrownBy(() -> service.create(reviewId, underUnapproved, EDITOR_USERNAME))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    void mergingKeepsTargetDataAndMovesSourceExamples() {
        Sense source = addSavedSense("Discarded wording", true, null);
        Sense target = addSavedSense("Target wording", true, null);
        Example moved = createExternalExample();
        ExampleService.assignToSense(moved, source);
        moved.setApproved(true);
        Example retained = createExternalExample();
        ExampleService.assignToSense(retained, target);
        retained.setApproved(true);

        var merged = service.merge(review.getId(), source.getId(), target.getId(), EDITOR_USERNAME).stream()
                .filter(sense -> sense.id().equals(target.getId())).findFirst().orElseThrow();

        assertThat(merged.id()).isEqualTo(target.getId());
        assertThat(merged.gloss()).isEqualTo("Target wording");
        assertThat(merged.approved()).isTrue();
        assertThat(moved.getSense()).isSameAs(target);
        assertThat(retained.getSense()).isSameAs(target);
        assertThat(moved.isApproved()).isFalse();
        assertThat(retained.isApproved()).isTrue();
        verify(senses).delete(source);
    }

    @Test
    void mergingProtectsExistingSensesReviewBoundariesAndSubsenses() {
        Sense source = addSavedSense("Source", false, null);
        Sense child = addSavedSense("Child", true, null);
        child.setParentSenseId(source.getId());
        Sense target = addSavedSense("Target", true, null);
        Sense existing = addSavedSense("Dictionary wording", false, 300);
        UUID reviewId = review.getId();
        UUID sourceId = source.getId();
        UUID otherReviewSenseId = UUID.randomUUID();

        // Into itself
        assertThatThrownBy(() -> service.merge(reviewId, sourceId, sourceId, EDITOR_USERNAME))
                .isInstanceOf(ConflictException.class);
        // Into a sense of another perēklis
        assertThatThrownBy(() -> service.merge(reviewId, sourceId, otherReviewSenseId, EDITOR_USERNAME))
                .isInstanceOf(ConflictException.class);
        // A dictionary sense into another sense
        assertThatThrownBy(() -> service.merge(reviewId, existing.getId(), target.getId(), EDITOR_USERNAME))
                .isInstanceOf(ConflictException.class);
        // Into its own subsense
        assertThatThrownBy(() -> service.merge(reviewId, sourceId, child.getId(), EDITOR_USERNAME))
                .isInstanceOf(ConflictException.class);
        // A sense that still has subsenses
        assertThatThrownBy(() -> service.merge(reviewId, sourceId, target.getId(), EDITOR_USERNAME))
                .isInstanceOf(ConflictException.class);

        assertThat(child.getParentSenseId()).isEqualTo(source.getId());
        verify(senses, never()).delete(any());
    }

    @Test
    void mergingIntoAnExistingRootPreservesDictionaryText() {
        Sense source = addSavedSense("Source", false, null);
        Sense target = addSavedSense("Dictionary wording", false, 300);

        service.merge(review.getId(), source.getId(), target.getId(), EDITOR_USERNAME);

        verify(senses).delete(source);
        assertThat(target.getGloss()).isEqualTo("Dictionary wording");
    }

    @Test
    void deletingASenseReleasesExamplesButDoesNotDeleteThem() {
        Sense sense = addSavedSense("Meaning", false, null);
        Example example = createExternalExample();
        ExampleService.assignToSense(example, sense);
        example.setApproved(true);
        service.delete(review.getId(), sense.getId(), EDITOR_USERNAME);
        assertThat(example.getSense()).isNull();
        assertThat(example.isApproved()).isFalse();
        verify(senses).delete(sense);
        verifyNoInteractions(examples);
    }

    @Test
    void closedReviewsRejectSenseChanges() {
        review.setStatus(ReviewStatus.COMPLETED);
        UUID reviewId = review.getId();
        UUID senseId = UUID.randomUUID();
        var request = createSenseRequest("Meaning", null, true);

        assertThatThrownBy(() -> service.create(reviewId, request, EDITOR_USERNAME))
                .isInstanceOf(ConflictException.class);
        assertThatThrownBy(() -> service.update(reviewId, senseId, request, EDITOR_USERNAME))
                .isInstanceOf(ConflictException.class);
        assertThatThrownBy(() -> service.delete(reviewId, senseId, EDITOR_USERNAME))
                .isInstanceOf(ConflictException.class);
        assertThatThrownBy(() -> service.merge(reviewId, senseId, senseId, EDITOR_USERNAME))
                .isInstanceOf(ConflictException.class);
        verify(senses, never()).save(any());
    }

    // Helpers

    // A sense already saved in the perēklis; approved and dictionary senses get the next number
    private Sense addSavedSense(String gloss, boolean approved, Integer existingId) {
        Integer orderNo = approved || existingId != null
                ? (int) saved.stream().filter(other -> other.getOrderNo() != null).count() + 1 : null;
        Sense sense = new Sense(UUID.randomUUID(), review.getId(), gloss, existingId, orderNo);
        sense.setApproved(approved);
        saved.add(sense);
        return sense;
    }

    // An example from another source (not a corpus) in this perēklis
    private Example createExternalExample() {
        return ExampleService.createExample(review.getId(), new SaveExampleRequest(ExampleSource.EXTERNAL, null, null,
                "vārds", "Example", "https://example.com", null, null, null));
    }

    // The data of the sense form: gloss, parent and approval
    private SaveSenseRequest createSenseRequest(String gloss, UUID parentSenseId, Boolean approved) {
        return new SaveSenseRequest(gloss, parentSenseId, approved);
    }
}
