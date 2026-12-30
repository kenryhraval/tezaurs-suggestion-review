package lv.tezaurs.tip.common.error;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

class ApiExceptionHandlerTest {
    private final ApiExceptionHandler handler = new ApiExceptionHandler();

    @Test
    void notFoundReturnsTheMessage() {
        var response = handler.notFound(new NotFoundException("missing"));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(response.getBody()).isEqualTo(new ApiError("missing"));
    }

    @Test
    void concurrentUpdatesExplainHowToRecover() {
        var response = handler.concurrentUpdate();

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(response.getBody()).isEqualTo(
                new ApiError("Dati pa šo laiku ir mainījušies. Pārlādējiet lapu un mēģiniet vēlreiz."));
    }
}
