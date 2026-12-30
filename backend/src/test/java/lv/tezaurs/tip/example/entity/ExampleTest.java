package lv.tezaurs.tip.example.entity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;
import lv.tezaurs.tip.common.error.ConflictException;
import lv.tezaurs.tip.example.dto.SaveExampleRequest;
import lv.tezaurs.tip.example.service.ExampleService;
import lv.tezaurs.tip.sense.entity.Sense;
import org.junit.jupiter.api.Test;

class ExampleTest {
    @Test
    void assigningAnExampleTwiceDoesNotDuplicateIt() {
        UUID reviewId = UUID.randomUUID();
        Sense sense = new Sense(reviewId);
        Example first = createExternalExample(reviewId, "Pirmais piemērs");
        Example second = createExternalExample(reviewId, "Otrais piemērs");
        assertThat(first.getSense()).isNull();

        ExampleService.assignToSense(first, sense);
        ExampleService.assignToSense(second, sense);
        ExampleService.assignToSense(first, sense);

        assertThat(sense.getExamples()).containsExactly(first, second);
        assertThat(first.getSense()).isSameAs(sense);
        assertThat(second.getSense()).isSameAs(sense);
    }

    @Test
    void reassignmentUpdatesBothSenseCollections() {
        UUID reviewId = UUID.randomUUID();
        Sense firstSense = new Sense(reviewId);
        Sense secondSense = new Sense(reviewId);
        Example example = createExternalExample(reviewId, "Piemērs");
        firstSense.setApproved(true);
        secondSense.setApproved(true);
        ExampleService.assignToSense(example, firstSense);
        ExampleService.assignToSense(example, secondSense);

        assertThat(example.getSense()).isSameAs(secondSense);
        assertThat(firstSense.getExamples()).isEmpty();
        assertThat(secondSense.getExamples()).containsExactly(example);
    }

    @Test
    void detachingKeepsTheExampleAvailableForReassignment() {
        UUID reviewId = UUID.randomUUID();
        Sense sense = new Sense(reviewId);
        Example example = createExternalExample(reviewId, "Piemērs");
        ExampleService.assignToSense(example, sense);

        ExampleService.assignToSense(example, null);

        assertThat(sense.getExamples()).isEmpty();
        assertThat(example.getSense()).isNull();
        assertThat(example.getCitation()).isEqualTo("Piemērs");
        Sense nextSense = new Sense(reviewId);
        ExampleService.assignToSense(example, nextSense);
        assertThat(example.getSense()).isSameAs(nextSense);
    }

    @Test
    void rejectsASenseFromAnotherReview() {
        Sense sense = new Sense(UUID.randomUUID());
        Example example = createExternalExample(UUID.randomUUID(), "Piemērs");

        assertThatThrownBy(() -> ExampleService.assignToSense(example, sense))
                .isInstanceOf(ConflictException.class);
        assertThat(example.getSense()).isNull();
        assertThat(sense.getExamples()).isEmpty();
    }

    // Helpers

    // An example from another source in this perēklis
    private Example createExternalExample(UUID reviewId, String citation) {
        return ExampleService.createExample(reviewId, new SaveExampleRequest(ExampleSource.EXTERNAL, null, null,
                "vārds", citation, "https://example.com", null, null, null));
    }
}
