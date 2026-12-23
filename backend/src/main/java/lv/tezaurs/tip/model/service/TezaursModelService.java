package lv.tezaurs.tip.model.service;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.annotation.PreDestroy;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Comparator;
import java.util.List;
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

    private static final Duration CLUSTERING_TIMEOUT = Duration.ofMinutes(3);
    private static final Duration DEFINITION_TIMEOUT = Duration.ofSeconds(90);

    private static final Duration MODEL_LIST_TIMEOUT = Duration.ofSeconds(10);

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

    private record ModelCatalog(List<Model> induce, List<Model> define) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record Model(String id, boolean available,
            @JsonProperty("default") boolean defaultModel) {
    }

    public List<ModelOptionResponse> getClusteringModels() {
        return availableModels(getModelCatalog().induce());
    }

    public List<ModelOptionResponse> getDefinitionModels() {
        return availableModels(getModelCatalog().define());
    }

    private ModelCatalog getModelCatalog() {
        return send("/models", null, ModelCatalog.class, MODEL_LIST_TIMEOUT);
    }

    private List<ModelOptionResponse> availableModels(List<Model> models) {
        return models.stream()
                .filter(Model::available)
                .sorted(Comparator.comparing(Model::defaultModel).reversed())
                .map(model -> new ModelOptionResponse(model.id(), model.id()))
                .toList();
    }

    public ClusteringResponseFromModel cluster(String modelId, SenseRequestForModel input) {
        if (input.usages().size() > MAX_CLUSTERING_USAGES) {
            throw new ConflictException("Tēzaura modelis vienā reizē var klasterēt līdz " + MAX_CLUSTERING_USAGES + " piemēriem.");
        }

        return send("/induce", modelPayload(modelId, input), ClusteringResponseFromModel.class, CLUSTERING_TIMEOUT);
    }

    public DefinitionResponseFromModel define(String modelId, SenseRequestForModel input) {
        return send("/define", modelPayload(modelId, input), DefinitionResponseFromModel.class, DEFINITION_TIMEOUT);
    }

    private ObjectNode modelPayload(String modelId, SenseRequestForModel input) {
        ObjectNode payload = json.valueToTree(input);
        if (modelId != null && !modelId.isBlank()) {
            payload.put("model", modelId);
        }
        return payload;
    }

    private <T> T send(String path, ObjectNode payload, Class<T> responseType, Duration timeout) {
        Integer httpStatus = null;
        try {
            HttpRequest.Builder requestBuilder = HttpRequest.newBuilder(URI.create(baseUrl + path))
                    .timeout(timeout);
            if (payload != null) {
                requestBuilder.header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(payload)));
            }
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
