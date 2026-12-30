package lv.tezaurs.tip.sense.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.IntStream;
import lv.tezaurs.tip.common.error.ConflictException;
import lv.tezaurs.tip.common.error.NotFoundException;
import lv.tezaurs.tip.common.error.SenseModelException;
import lv.tezaurs.tip.example.dto.SaveExampleRequest;
import lv.tezaurs.tip.example.entity.Example;
import lv.tezaurs.tip.example.entity.ExampleSource;
import lv.tezaurs.tip.model.dto.DefinitionResponseFromModel;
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
import lv.tezaurs.tip.sense.dto.GenerateDefinitionRequest;
import lv.tezaurs.tip.sense.entity.Sense;
import lv.tezaurs.tip.sense.repository.SenseRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;

class SenseDefinitionServiceTest {
    private final ReviewRepository reviews = mock(ReviewRepository.class);
    private final ExampleService examples = mock(ExampleService.class);
    private final TezaursModelService tezaursModel = mock(TezaursModelService.class);
    private final SenseRepository senseRepository = mock(SenseRepository.class);
    private final ReviewAccessService reviewAccessService = new ReviewAccessService(reviews);
    private final SenseService senseService = new SenseService(senseRepository, null, examples, reviewAccessService);
    private final SenseDefinitionService definitions = new SenseDefinitionService(
            examples, tezaursModel, senseRepository, reviewAccessService, senseService);
    private final Review review = new Review("vārds", ReviewStatus.NEW, "review01");
    private final Sense target = createSense("Jauna nozīme", null);
    private final Sense other = createSense("Cita nozīme", null);
    private final Sense dictionarySense = createSense("Esošā nozīme", 7);
    private final GenerateDefinitionRequest request = new GenerateDefinitionRequest(null);

    // A new sense perēklis at the drafting stage with three senses: the target, another new one and a dictionary
    // sense
    @BeforeEach
    void setUpReview() {
        review.setStatus(ReviewStatus.IN_PROGRESS);
        review.setType(ReviewType.SENSE);
        review.setStage(ReviewStage.DRAFTING);
        review.setMatchedEntryId(100);
        when(reviews.findById(review.getId())).thenReturn(Optional.of(review));
        when(reviews.findLockedById(review.getId())).thenReturn(Optional.of(review));
        when(senseRepository.findByIdAndReviewId(target.getId(), review.getId())).thenReturn(Optional.of(target));
        when(senseRepository.findAllByReviewIdOrderByCreatedAtAscIdAsc(review.getId()))
                .thenReturn(List.of(target, other, dictionarySense));
    }

    @Test
    void definesTheSenseFromItsApprovedExamplesAndOnlyTheGlossesOfOtherSenses() {
        Example selected = createExample(target, "Vārds lietots tekstā.", true);
        Example unmarked = createExample(target, "Šo vārdu lieto tekstā.", true);
        Example unapproved = createExample(target, "Vārds ir neapstiprinātā piemērā.", false);
        Example dictionaryExample = createExample(dictionarySense, "Vārds ir lietots citā nozīmē.", true);
        when(examples.findForReview(review.getId())).thenReturn(List.of(unmarked, selected, unapproved, dictionaryExample));
        when(tezaursModel.define(isNull(), any())).thenReturn(new DefinitionResponseFromModel(" Jaunais skaidrojums "));

        var response = definitions.generateSenseDefinition(review.getId(), target.getId(), request, "editor");

        var context = List.of(
                new SenseContext(other.getGloss(), null, List.of()),
                new SenseContext(dictionarySense.getGloss(), null, List.of()));
        verify(tezaursModel).define(null, new SenseRequestForModel("vārds", List.of("«Vārds» lietots tekstā."), context));
        assertThat(target.getGeneratedDefinition()).isEqualTo("Jaunais skaidrojums");
        assertThat(response.generatedDefinition()).isEqualTo(target.getGeneratedDefinition());
        assertThat(response.gloss()).isEqualTo("Jauna nozīme");
    }

    @Test
    void reportsWhenTheSenseWasDeletedDuringGeneration() {
        when(examples.findForReview(review.getId()))
                .thenReturn(List.of(createExample(target, "Vārds lietots tekstā.", true)));
        when(senseRepository.findByIdAndReviewId(target.getId(), review.getId())).thenReturn(Optional.empty());
        when(tezaursModel.define(isNull(), any())).thenReturn(new DefinitionResponseFromModel("Jaunais skaidrojums"));

        UUID reviewId = review.getId();
        UUID senseId = target.getId();

        assertThatThrownBy(() -> definitions.generateSenseDefinition(reviewId, senseId, request, "editor"))
                .isInstanceOf(NotFoundException.class);
    }

    @Test
    void sendsOnlyOneTezaursRequestWithAtMostTenExamplesFromTheTarget() {
        var savedExamples = new ArrayList<>(IntStream.range(0, 12)
                .mapToObj(index -> createExample(target, "Vārds teikumā " + index, true)).toList());
        savedExamples.add(createExample(other, "Šis vārds ir citā nozīmē.", true));
        when(examples.findForReview(review.getId())).thenReturn(savedExamples);
        String modelId = "gpt-6-luna";
        when(tezaursModel.define(eq(modelId), any())).thenReturn(new DefinitionResponseFromModel("Skaidrojums"));

        definitions.generateSenseDefinition(review.getId(), target.getId(),
                new GenerateDefinitionRequest(modelId), "editor");

        var input = ArgumentCaptor.forClass(SenseRequestForModel.class);
        verify(tezaursModel).define(eq(modelId), input.capture());
        assertThat(input.getValue().usages()).hasSize(10).allMatch(text -> text.startsWith("«Vārds» teikumā "));
        assertThat(input.getValue().senses()).extracting(SenseContext::gloss)
                .containsExactly(other.getGloss(), dictionarySense.getGloss());
    }

    // A blank definition, or one longer than 10 000 characters
    @ParameterizedTest
    @ValueSource(ints = {0, 10_001})
    void rejectsBlankOrOversizedDefinitions(int length) {
        when(examples.findForReview(review.getId())).thenReturn(List.of(createExample(target, "Vārds tekstā.", true)));
        when(tezaursModel.define(any(), any())).thenReturn(new DefinitionResponseFromModel(" " + "a".repeat(length)));
        UUID reviewId = review.getId();
        UUID senseId = target.getId();

        assertThatThrownBy(() -> definitions.generateSenseDefinition(reviewId, senseId, request, "editor"))
                .isInstanceOf(SenseModelException.class);
        assertThat(target.getGeneratedDefinition()).isNull();
    }

    @Test
    void requiresAnApprovedExampleOfTheRequestedSense() {
        when(examples.findForReview(review.getId())).thenReturn(List.of(createExample(other, "Vārds tekstā.", true)));
        UUID reviewId = review.getId();
        UUID senseId = target.getId();

        assertThatThrownBy(() -> definitions.generateSenseDefinition(reviewId, senseId, request, "editor"))
                .isInstanceOf(ConflictException.class);
        verifyNoInteractions(tezaursModel);
    }

    @Test
    void rejectsAnUnknownSenseBeforeCallingAModel() {
        UUID reviewId = review.getId();
        UUID unknownSenseId = UUID.randomUUID();

        assertThatThrownBy(() -> definitions.generateSenseDefinition(reviewId, unknownSenseId, request, "editor"))
                .isInstanceOf(NotFoundException.class);
        verifyNoInteractions(examples, tezaursModel);
    }

    @Test
    void closedReviewsCannotGenerateDefinitions() {
        review.setStatus(ReviewStatus.NEEDS_EXPERT);
        UUID reviewId = review.getId();
        UUID senseId = target.getId();

        assertThatThrownBy(() -> definitions.generateSenseDefinition(reviewId, senseId, request, "editor"))
                .isInstanceOf(ConflictException.class);
        verifyNoInteractions(tezaursModel);
    }

    // Helpers

    // A sense of this perēklis; existingId marks a dictionary sense
    private Sense createSense(String gloss, Integer existingId) {
        return new Sense(UUID.randomUUID(), review.getId(), gloss, existingId, 1);
    }

    // An example assigned to the sense, approved or not
    private Example createExample(Sense sense, String citation, boolean approved) {
        Example example = ExampleService.createExample(review.getId(), new SaveExampleRequest(ExampleSource.EXTERNAL, null, null,
                "vārds", citation, "https://example.com", null, null, null));
        ExampleService.assignToSense(example, sense);
        example.setApproved(approved);
        return example;
    }
}
