package lv.tezaurs.tip.model.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import lv.tezaurs.tip.common.error.ConflictException;
import lv.tezaurs.tip.model.dto.ModelOptionResponse;
import lv.tezaurs.tip.model.dto.SenseRequestForModel;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class CommercialModelServiceTest {
    private final CommercialModelService service = new CommercialModelService("https://private-provider.example/v1",
            "private-key", "", "");

    @Test
    void modelOptionsDoNotExposeProviderCredentials() {
        var models = service.getModelOptions();

        assertThat(models).containsExactly(
                new ModelOptionResponse("gemini-flash-lite", "Gemini Flash-Lite"),
                new ModelOptionResponse("groq-gpt-oss", "GPT-OSS 120B (Groq)"));
        assertThat(JsonMapper.builder().build().writeValueAsString(models))
                .doesNotContain("private-key", "private-provider", "gemini-3.5-flash-lite", "openai/gpt-oss-120b");
    }

    @Test
    void unknownAndIncompleteModelsAreRejected() {
        var input = new SenseRequestForModel("vārds", List.of(), List.of());

        assertThatThrownBy(() -> service.cluster("missing", input))
                .isInstanceOf(ConflictException.class);

        assertThatThrownBy(() -> service.cluster("groq-gpt-oss", input))
                .isInstanceOf(ConflictException.class);
    }
}
