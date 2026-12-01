package lv.tezaurs.tip.model.service;

import jakarta.annotation.PreDestroy;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import lombok.extern.slf4j.Slf4j;
import lv.tezaurs.tip.common.error.ConflictException;
import lv.tezaurs.tip.common.error.SenseModelException;
import lv.tezaurs.tip.model.dto.ClusteringResponseFromModel;
import lv.tezaurs.tip.model.dto.DefinitionResponseFromModel;
import lv.tezaurs.tip.model.dto.ModelOptionResponse;
import lv.tezaurs.tip.model.dto.SenseRequestForModel;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

@Service
@Slf4j
public class TezaursModelService {
    public static final int MAX_CLUSTERING_USAGES = 200;
    public static final int MAX_DEFINITION_USAGES = 10;

    private static final Duration CLUSTERING_TIMEOUT = Duration.ofMinutes(3);
    private static final Duration DEFINITION_TIMEOUT = Duration.ofSeconds(90);

    private static final List<Model> MODELS = List.of(
            new Model("tezaurs", "Artūra modelis (mierīgais)",
                    "lv-senses-v1", "cautious", "def_b_rw", "Artūra modelis"),
            new Model("tezaurs-eager", "Artūra modelis (dedzīgais)",
                    "lv-senses-v1", "eager", null, null),
            new Model("tezaurs-gpt-6-luna", "GPT-6 Luna",
                    "gpt-6-luna", null, "gpt-6-luna", null));

    private final String baseUrl;
    private final String apiKey;

    private final JsonMapper json = JsonMapper.builder().build();
    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .build();

    public TezaursModelService(@Value("${model.tezaurs.base-url}") String baseUrl,
            @Value("${model.tezaurs.api-key}") String apiKey) {
        this.baseUrl = baseUrl;
        this.apiKey = apiKey;
    }

    private record Model(String id, String label, String clusteringModel, String clusteringMode, String definitionModel,
            String definitionLabel) {
    }

    public List<ModelOptionResponse> getClusteringModels() {
        return MODELS.stream()
                .map(model -> new ModelOptionResponse(model.id(), model.label()))
                .toList();
    }

    public List<ModelOptionResponse> getDefinitionModels() {
        return MODELS.stream()
                .filter(model -> model.definitionModel() != null)
                .map(model -> new ModelOptionResponse(model.id(),
                        model.definitionLabel() == null ? model.label() : model.definitionLabel()))
                .toList();
    }

    public boolean hasModel(String modelId) {
        return findModel(modelId).isPresent();
    }

    public ClusteringResponseFromModel cluster(String modelId, SenseRequestForModel input) {
        Model model = requireModel(modelId);
        if (input.usages().size() > MAX_CLUSTERING_USAGES) {
            throw new ConflictException("Tēzaura MI vienā reizē var klasterēt līdz " + MAX_CLUSTERING_USAGES + " piemēriem.");
        }

        ObjectNode requestPayload = json.valueToTree(input);
        requestPayload.put("model", model.clusteringModel());
        if (model.clusteringMode() != null) {
            requestPayload.put("new_sense_mode", model.clusteringMode());
        }

        return post("/induce", requestPayload, ClusteringResponseFromModel.class, CLUSTERING_TIMEOUT);
    }

    public DefinitionResponseFromModel define(String modelId, SenseRequestForModel input) {
        String definitionModel = requireModel(modelId).definitionModel();
        if (definitionModel == null) {
            throw new ConflictException("Izvēlētais MI modelis neveido skaidrojumus.");
        }

        ObjectNode requestPayload = json.valueToTree(input);
        requestPayload.put("model", definitionModel);
        return post("/define", requestPayload, DefinitionResponseFromModel.class, DEFINITION_TIMEOUT);
    }

    private Model requireModel(String modelId) {
        return findModel(modelId)
                .orElseThrow(() -> new ConflictException("Izvēlētais MI modelis nav konfigurēts."));
    }

    private Optional<Model> findModel(String modelId) {
        return MODELS.stream().filter(model -> model.id().equals(modelId)).findFirst();
    }

    private <T> T post(String path, ObjectNode requestPayload, Class<T> responseType, Duration timeout) {
        Integer httpStatus = null;
        try {
            HttpRequest.Builder requestBuilder = HttpRequest.newBuilder(URI.create(baseUrl + path))
                    .timeout(timeout)
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(requestPayload)));
            if (!apiKey.isBlank()) {
                requestBuilder.header("Authorization", "Bearer " + apiKey);
            }

            HttpResponse<String> response = httpClient.send(requestBuilder.build(), HttpResponse.BodyHandlers.ofString());
            httpStatus = response.statusCode();
            if (httpStatus != 200) {
                throw new IOException("Tēzaurs model API returned HTTP " + httpStatus);
            }

            return json.readValue(response.body(), responseType);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new SenseModelException(exception);
        } catch (IOException | RuntimeException exception) {
            log.warn("Tēzaurs model request failed: endpoint={}, httpStatus={}, errorType={}",
                    path, httpStatus, exception.getClass().getSimpleName());
            throw new SenseModelException(exception);
        }
    }

    @PreDestroy
    void close() {
        httpClient.close();
    }
}
