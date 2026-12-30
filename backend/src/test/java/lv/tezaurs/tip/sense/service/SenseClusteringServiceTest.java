package lv.tezaurs.tip.sense.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lv.tezaurs.tip.common.error.ConflictException;
import lv.tezaurs.tip.common.error.SenseModelException;
import lv.tezaurs.tip.example.dto.SaveExampleRequest;
import lv.tezaurs.tip.example.entity.Example;
import lv.tezaurs.tip.example.entity.ExampleSource;
import lv.tezaurs.tip.model.dto.ClusteringResponseFromModel;
import lv.tezaurs.tip.model.dto.SenseRequestForModel.SenseContext;
import lv.tezaurs.tip.model.dto.SenseRequestForModel;
import lv.tezaurs.tip.model.service.TezaursModelService;
import lv.tezaurs.tip.review.entity.Review;
import lv.tezaurs.tip.review.entity.ReviewStage;
import lv.tezaurs.tip.review.entity.ReviewStatus;
import lv.tezaurs.tip.review.entity.ReviewType;
import lv.tezaurs.tip.review.repository.ReviewRepository;
import lv.tezaurs.tip.review.service.ReviewAccessService;
import lv.tezaurs.tip.example.service.ExampleService;
import lv.tezaurs.tip.sense.dto.ClusterSensesRequest;
import lv.tezaurs.tip.sense.dto.SenseCluster;
import lv.tezaurs.tip.sense.dto.SenseResponse;
import lv.tezaurs.tip.sense.dto.UnassignedExamples;
import lv.tezaurs.tip.sense.entity.Sense;
import lv.tezaurs.tip.sense.repository.SenseRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;

class SenseClusteringServiceTest {
    private static final ClusterSensesRequest DEFAULT_REQUEST = new ClusterSensesRequest(null);

    private final ReviewRepository reviews = mock(ReviewRepository.class);
    private final ExampleService examples = mock(ExampleService.class);
    private final TezaursModelService tezaursModel = mock(TezaursModelService.class);
    private final SenseRepository senseRepository = mock(SenseRepository.class);
    private final SenseService senses = mock(SenseService.class);
    private final SenseClusteringService service =
            new SenseClusteringService(examples, tezaursModel, senseRepository, senses,
                    new ReviewAccessService(reviews));

    private final Review review = new Review("vārds", ReviewStatus.IN_PROGRESS, "review01");
    private final Sense existingSense = new Sense(UUID.randomUUID(), review.getId(), "Esošā nozīme", 7, 1);

    // A new sense perēklis in progress at the drafting stage, with one dictionary sense (S1)
    @BeforeEach
    void prepareReview() {
        review.setType(ReviewType.SENSE);
        review.setStage(ReviewStage.DRAFTING);
        review.setMatchedEntryId(100);
        when(reviews.findById(review.getId())).thenReturn(Optional.of(review));
        when(senseRepository.findAllByReviewIdOrderByCreatedAtAscIdAsc(review.getId()))
                .thenReturn(List.of(existingSense));
    }

    @Test
    void mapsAssignmentsAndExplicitNoiseToSavedExamples() {
        var existingMatch = example("Vārds tekstā.");
        var newMatch = example("Vārds citā tekstā.");
        var noise = example("Vārds bez konteksta.");
        when(examples.findForReview(review.getId()))
                .thenReturn(List.of(example("Izlaists piemērs."), existingMatch, newMatch, noise));
        when(tezaursModel.cluster(any(), any())).thenReturn(new ClusteringResponseFromModel(
                List.of(senseCluster("S1", "existing", null, 1),
                        new ClusteringResponseFromModel.SenseCluster("J1", "new", "Jauna nozīme", List.of(2), "Cits lietojums", "pārnesta", 0.8)),
                List.of(new ClusteringResponseFromModel.NoiseCluster("UNK", "Nepietiek konteksta", List.of(3, 3, 1)))));
        var assignments = List.of(
                new SenseCluster("Esošā nozīme", existingSense.getId(), List.of(existingMatch.getId())),
                new SenseCluster("Jauna nozīme", null, List.of(newMatch.getId()), "Cits lietojums", "pārnesta", 0.8));
        var unassigned = List.of(new UnassignedExamples("UNK", "Nepietiek konteksta", List.of(noise.getId())));
        var updatedSenses = List.of(SenseResponse.from(existingSense));
        when(senses.applyClusteringResults(review.getId(), assignments, unassigned, "editor")).thenReturn(updatedSenses);

        assertThat(service.clusterExamples(review.getId(), DEFAULT_REQUEST, "editor")).isEqualTo(updatedSenses);

        verify(tezaursModel).cluster(null, new SenseRequestForModel("vārds",
                List.of("«Vārds» tekstā.", "«Vārds» citā tekstā.", "«Vārds» bez konteksta."),
                List.of(new SenseContext("Esošā nozīme", null, List.of()))));
    }

    @Test
    void appliesResultsAfterTheModelReturns() {
        var example = example("Vārds tekstā.");
        when(examples.findForReview(review.getId())).thenReturn(List.of(example));
        when(tezaursModel.cluster(any(), any()))
                .thenReturn(clustering(senseCluster("S1", "existing", null, 1)));

        service.clusterExamples(review.getId(), DEFAULT_REQUEST, "editor");

        var calls = inOrder(tezaursModel, senses);
        calls.verify(tezaursModel).cluster(any(), any());
        calls.verify(senses).applyClusteringResults(eq(review.getId()), anyList(), anyList(), eq("editor"));
    }

    @Test
    void skipsUnmarkedExamplesBeforeNumberingTezaursUsages() {
        var usable = example("Šis vārds ir dzirdams raidījumā «Rīts».");
        when(examples.findForReview(review.getId())).thenReturn(List.of(example("Bez meklētā termina."), usable));
        when(tezaursModel.cluster(eq("discovered-cluster-model"), any()))
                .thenReturn(clustering(senseCluster("S1", "existing", null, 1)));

        service.clusterExamples(review.getId(), new ClusterSensesRequest("discovered-cluster-model"), "editor");

        verify(tezaursModel).cluster(eq("discovered-cluster-model"),
                argThat(input -> input.usages().equals(List.of("Šis «vārds» ir dzirdams raidījumā “Rīts”."))));
        verify(senses).applyClusteringResults(review.getId(),
                List.of(new SenseCluster("Esošā nozīme", existingSense.getId(), List.of(usable.getId()))), List.of(), "editor");
    }

    @Test
    void prioritizesUnassignedExamplesAndSkipsApprovedOnes() {
        var assignedExample = example("Vārds ar nozīmi.");
        ExampleService.assignToSense(assignedExample, existingSense);
        var noiseExample = example("Vārds bez konteksta.");
        noiseExample.setModelNoise("UNK", "Nepietiek konteksta.");
        var unassignedExample = example("Vārds teikumā.");
        var approvedExample = example("Apstiprināts vārds teikumā.");
        ExampleService.assignToSense(approvedExample, existingSense);
        approvedExample.setApproved(true);

        when(examples.findForReview(review.getId()))
                .thenReturn(List.of(assignedExample, noiseExample, approvedExample, unassignedExample));
        when(tezaursModel.cluster(any(), any())).thenReturn(clustering());

        service.clusterExamples(review.getId(), DEFAULT_REQUEST, "editor");

        var input = ArgumentCaptor.forClass(SenseRequestForModel.class);
        verify(tezaursModel).cluster(isNull(), input.capture());
        assertThat(input.getValue().usages()).containsExactly(
                "«Vārds» teikumā.", "«Vārds» ar nozīmi.", "«Vārds» bez konteksta.");
    }

    @Test
    void keepsTheFirstAssignmentForDuplicateExampleNumbers() {
        var first = example("Vārds pirmajā piemērā.");
        var second = example("Vārds otrajā piemērā.");
        when(examples.findForReview(review.getId())).thenReturn(List.of(first, second));
        when(tezaursModel.cluster(any(), any())).thenReturn(clustering(
                senseCluster("J1", "new", "Pirmā nozīme", 1, 1),
                senseCluster("J2", "new", "Otra nozīme", 1, 2)));

        service.clusterExamples(review.getId(), DEFAULT_REQUEST, "editor");

        verify(senses).applyClusteringResults(review.getId(), List.of(
                new SenseCluster("Pirmā nozīme", null, List.of(first.getId())),
                new SenseCluster("Otra nozīme", null, List.of(second.getId()))), List.of(), "editor");
    }

    // There is one example (usage 1) and one existing sense (S1)
    @ParameterizedTest
    @CsvSource(delimiter = '|', nullValues = "null", textBlock = """
            # label | kind     | definition | usage
            J1      | new      | Nozīme     | 2
            S2      | existing | null       | 1
            """)
    void rejectsUnknownLabelsAndUsageNumbersBeforeSaving(String label, String kind, String definition, int usage) {
        when(examples.findForReview(review.getId())).thenReturn(List.of(example("Vārds piemērā.")));
        when(tezaursModel.cluster(any(), any())).thenReturn(clustering(senseCluster(label, kind, definition, usage)));
        UUID reviewId = review.getId();

        assertThatThrownBy(() -> service.clusterExamples(reviewId, DEFAULT_REQUEST, "editor"))
                .isInstanceOf(SenseModelException.class);
        verify(senses, never()).applyClusteringResults(any(), anyList(), anyList(), anyString());
    }

    @Test
    void requiresAnExampleToCluster() {
        UUID reviewId = review.getId();

        assertThatThrownBy(() -> service.clusterExamples(reviewId, DEFAULT_REQUEST, "editor"))
                .isInstanceOf(ConflictException.class);
        verifyNoInteractions(tezaursModel);
    }

    @Test
    void closedReviewsCannotBeClustered() {
        review.setStatus(ReviewStatus.NEEDS_EXPERT);
        UUID reviewId = review.getId();

        assertThatThrownBy(() -> service.clusterExamples(reviewId, DEFAULT_REQUEST, "editor"))
                .isInstanceOf(ConflictException.class);
        verifyNoInteractions(tezaursModel);
    }

    // Helpers

    // An unassigned example with this text
    private Example example(String citation) {
        return ExampleService.createExample(review.getId(), new SaveExampleRequest(ExampleSource.EXTERNAL, null, null,
                "vārds", citation, "https://example.com", null, null, null));
    }

    // One sense in the model answer: label (S… existing, J… new), kind, definition and usage numbers
    private static ClusteringResponseFromModel.SenseCluster senseCluster(String id, String kind, String definition, Integer... usages) {
        return new ClusteringResponseFromModel.SenseCluster(id, kind, definition, List.of(usages), null, null, null);
    }

    // A model answer with these senses and no noise
    private static ClusteringResponseFromModel clustering(ClusteringResponseFromModel.SenseCluster... clusters) {
        return new ClusteringResponseFromModel(List.of(clusters), List.of());
    }
}
