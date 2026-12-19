package lv.tezaurs.tip.sense.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.IntStream;
import lv.tezaurs.tip.common.web.ProxyUsernameResolver;
import lv.tezaurs.tip.common.error.ConflictException;
import lv.tezaurs.tip.common.error.NotFoundException;
import lv.tezaurs.tip.common.error.SenseModelException;
import lv.tezaurs.tip.example.dto.SaveExampleRequest;
import lv.tezaurs.tip.example.entity.Example;
import lv.tezaurs.tip.example.entity.ExampleSource;
import lv.tezaurs.tip.model.dto.DefinitionRequestForModel;
import lv.tezaurs.tip.model.dto.DefinitionResponseFromModel;
import lv.tezaurs.tip.model.dto.SenseRequestForModel.SenseContext;
import lv.tezaurs.tip.model.dto.SenseRequestForModel;
import lv.tezaurs.tip.model.service.CommercialModelService;
import lv.tezaurs.tip.model.service.TezaursModelService;
import lv.tezaurs.tip.review.entity.Review;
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
import org.mockito.ArgumentCaptor;

class SenseDefinitionServiceTest {
    private final ReviewRepository reviews = mock(ReviewRepository.class);
    private final ExampleService examples = mock(ExampleService.class);
    private final CommercialModelService model = mock(CommercialModelService.class);
    private final TezaursModelService tezaursModel = mock(TezaursModelService.class);
    private final SenseRepository senseRepository = mock(SenseRepository.class);
    private final ProxyUsernameResolver proxyUsernameResolver = spy(new ProxyUsernameResolver());
    private final ReviewAccessService reviewAccessService = new ReviewAccessService(reviews, proxyUsernameResolver);
    private final SenseService senseService = new SenseService(senseRepository, null, examples, reviewAccessService);
    private final SenseDefinitionService definitions = new SenseDefinitionService(
            examples, model, tezaursModel, senseRepository, reviewAccessService, senseService);
    private final Review review = new Review("vārds", ReviewStatus.NEW, "review01");
    private final Sense target = createSense("Jauna nozīme", null);
    private final Sense other = createSense("Cita nozīme", null);
    private final Sense dictionarySense = createSense("Esošā nozīme", 7);
    private final GenerateDefinitionRequest request = new GenerateDefinitionRequest(null);

    @BeforeEach
    void setUpReview() {
        when(proxyUsernameResolver.usernameFrom("editor")).thenReturn(Optional.of("editor"));
        review.setStatus(ReviewStatus.IN_PROGRESS);
        review.setType(ReviewType.SENSE);
        review.setMatchedEntryId(100);
        when(reviews.findById(review.getId())).thenReturn(Optional.of(review));
        when(reviews.findLockedById(review.getId())).thenReturn(Optional.of(review));
        when(senseRepository.findByIdAndReviewId(target.getId(), review.getId())).thenReturn(Optional.of(target));
        when(senseRepository.findAllByReviewIdOrderByCreatedAtAscIdAsc(review.getId()))
                .thenReturn(List.of(target, other, dictionarySense));
    }

    @Test
    void definesTheSenseFromItsApprovedExamplesAndOnlyTheGlossesOfOtherSenses() {
        Example selected = createExample(target, "Šo vārdu lieto tekstā.", true);
        Example unapproved = createExample(target, "Vārds ir neapstiprinātā piemērā.", false);
        Example dictionaryExample = createExample(dictionarySense, "Vārds ir lietots citā nozīmē.", true);
        when(examples.findForReview(review.getId())).thenReturn(List.of(selected, unapproved, dictionaryExample));
        when(model.define(isNull(), any())).thenReturn(new DefinitionResponseFromModel(" Jaunais skaidrojums "));

        var response = definitions.generateSenseDefinition(review.getId(), target.getId(), request, "editor");

        var targetInput = new DefinitionRequestForModel.Sense(target.getGloss(), List.of(selected.getCitation()));
        var context = List.of(
                new DefinitionRequestForModel.Sense(other.getGloss(), List.of()),
                new DefinitionRequestForModel.Sense(dictionarySense.getGloss(), List.of()));
        verify(model).define(null, new DefinitionRequestForModel("vārds", targetInput, context));
        assertThat(target.getGeneratedDefinition()).isEqualTo("Jaunais skaidrojums");
        assertThat(response.generatedDefinition()).isEqualTo(target.getGeneratedDefinition());
        assertThat(response.gloss()).isEqualTo("Jauna nozīme");
    }

    @Test
    void reportsWhenTheSenseWasDeletedDuringGeneration() {
        when(examples.findForReview(review.getId()))
                .thenReturn(List.of(createExample(target, "Šo vārdu lieto tekstā.", true)));
        when(senseRepository.findByIdAndReviewId(target.getId(), review.getId())).thenReturn(Optional.empty());
        when(model.define(isNull(), any())).thenReturn(new DefinitionResponseFromModel("Jaunais skaidrojums"));

        assertThatThrownBy(() -> definitions.generateSenseDefinition(review.getId(), target.getId(), request, "editor"))
                .isInstanceOf(NotFoundException.class)
                .hasMessage("Nozīme netika atrasta.");
    }

    @Test
    void sendsOnlyOneTezaursRequestWithAtMostTenExamplesFromTheTarget() {
        var savedExamples = new ArrayList<>(IntStream.range(0, 12)
                .mapToObj(index -> createExample(target, "Vārds teikumā " + index, true)).toList());
        savedExamples.add(createExample(other, "Šis vārds ir citā nozīmē.", true));
        when(examples.findForReview(review.getId())).thenReturn(savedExamples);
        String modelId = "tezaurs-gpt-6-luna";
        when(tezaursModel.hasModel(modelId)).thenReturn(true);
        when(tezaursModel.define(eq(modelId), any())).thenReturn(new DefinitionResponseFromModel("Skaidrojums"));

        definitions.generateSenseDefinition(review.getId(), target.getId(),
                new GenerateDefinitionRequest(modelId), "editor");

        var input = ArgumentCaptor.forClass(SenseRequestForModel.class);
        verify(tezaursModel).define(eq(modelId), input.capture());
        assertThat(input.getValue().usages()).hasSize(10).allMatch(text -> text.startsWith("«Vārds» teikumā "));
        assertThat(input.getValue().senses()).extracting(SenseContext::gloss)
                .containsExactly(other.getGloss(), dictionarySense.getGloss());
    }

    @Test
    void rejectsBlankOrOversizedDefinitions() {
        when(examples.findForReview(review.getId())).thenReturn(List.of(createExample(target, "Vārds tekstā.", true)));
        when(model.define(any(), any()))
                .thenReturn(new DefinitionResponseFromModel(" "), new DefinitionResponseFromModel("a".repeat(10001)));

        for (int attempt = 0; attempt < 2; attempt++) {
            assertThatThrownBy(() -> definitions.generateSenseDefinition(review.getId(), target.getId(), request, "editor"))
                    .isInstanceOf(SenseModelException.class);
        }
        assertThat(target.getGeneratedDefinition()).isNull();
    }

    @Test
    void requiresAnApprovedExampleOfTheRequestedSense() {
        when(examples.findForReview(review.getId())).thenReturn(List.of(createExample(other, "Vārds tekstā.", true)));

        assertThatThrownBy(() -> definitions.generateSenseDefinition(review.getId(), target.getId(), request, "editor"))
                .isInstanceOf(ConflictException.class);
        verifyNoInteractions(model, tezaursModel);
    }

    @Test
    void rejectsAnUnknownSenseBeforeCallingAModel() {
        assertThatThrownBy(() -> definitions.generateSenseDefinition(review.getId(), UUID.randomUUID(), request, "editor"))
                .isInstanceOf(NotFoundException.class);
        verifyNoInteractions(examples, model, tezaursModel);
    }

    @Test
    void requiresAnEditableReview() {
        assertThatThrownBy(() -> definitions.generateSenseDefinition(UUID.randomUUID(), target.getId(), request, "editor"))
                .isInstanceOf(NotFoundException.class);
        review.setType(ReviewType.UNKNOWN);
        assertThatThrownBy(() -> definitions.generateSenseDefinition(review.getId(), target.getId(), request, "editor"))
                .isInstanceOf(ConflictException.class);
        review.setType(ReviewType.SENSE);
        review.setStatus(ReviewStatus.NEEDS_EXPERT);
        assertThatThrownBy(() -> definitions.generateSenseDefinition(review.getId(), target.getId(), request, "editor"))
                .isInstanceOf(ConflictException.class);
        verifyNoInteractions(model, tezaursModel);
    }

    private Sense createSense(String gloss, Integer existingId) {
        return new Sense(UUID.randomUUID(), review.getId(), gloss, existingId, 1);
    }

    private Example createExample(Sense sense, String citation, boolean approved) {
        Example example = ExampleService.createExample(review.getId(), new SaveExampleRequest(ExampleSource.EXTERNAL, null, null,
                "vārds", citation, "https://example.com", null, null, null));
        ExampleService.assignToSense(example, sense);
        example.setApproved(approved);
        return example;
    }
}
