package lv.tezaurs.tip.model.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.LinkedBlockingQueue;
import lv.tezaurs.tip.common.error.ConflictException;
import lv.tezaurs.tip.model.dto.ModelOptionResponse;
import lv.tezaurs.tip.model.dto.SenseRequestForModel.SenseContext;
import lv.tezaurs.tip.model.dto.SenseRequestForModel;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class TezaursModelServiceTest {
    private final JsonMapper json = JsonMapper.builder().build();

    @Test
    void listsTheEagerVariantOnlyForClustering() {
        var service = new TezaursModelService("", "");
        try {
            assertThat(service.getClusteringModels()).extracting(ModelOptionResponse::id)
                    .contains("tezaurs-eager");
            assertThat(service.getDefinitionModels()).extracting(ModelOptionResponse::id)
                    .containsExactly("tezaurs", "tezaurs-gpt-6-luna");
        } finally {
            service.close();
        }
    }

    @ParameterizedTest
    @CsvSource({
            "tezaurs, cautious, lv-senses-v1, def_b_rw",
            "tezaurs-eager, eager, lv-senses-v1,",
            "tezaurs-gpt-6-luna, '', gpt-6-luna, gpt-6-luna"
    })
    void sendsTheSelectedModelsForEachTask(String modelId, String expectedMode,
            String expectedClusteringModel, String expectedDefinitionModel) throws Exception {
        var requests = new LinkedBlockingQueue<ReceivedRequest>();
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/", exchange -> {
            try (exchange) {
                String path = exchange.getRequestURI().getPath();
                requests.add(new ReceivedRequest(path, exchange.getRequestMethod(),
                        exchange.getRequestHeaders().getFirst("Authorization"), json.readTree(exchange.getRequestBody())));

                String body = switch (path) {
                    case "/v1/induce" -> """
                            {
                              "senses": [
                                {
                                  "id": "J1",
                                  "kind": "new",
                                  "definition": "Skaidrojums",
                                  "usages": [1],
                                  "confidence": 0.95
                                }
                              ],
                              "noise": []
                            }
                            """;
                    case "/v1/define" -> """
                            {"definition": "Precizēts skaidrojums"}
                            """;
                    default -> throw new IllegalArgumentException(path);
                };

                byte[] response = body.getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(200, response.length);
                exchange.getResponseBody().write(response);
            }
        });
        server.start();
        var client = new TezaursModelService("http://127.0.0.1:" + server.getAddress().getPort() + "/v1", "test-key");

        try {
            String usage = "Noklikšķini ar «peli».";
            var context = new SenseContext("neliels grauzējs", null, List.of());
            var senseInput = new SenseRequestForModel("pele", List.of(usage), List.of(context));
            var clustering = client.cluster(modelId, senseInput);

            assertThat(clustering.senses()).singleElement().satisfies(cluster -> {
                assertThat(cluster.definition()).isEqualTo("Skaidrojums");
                assertThat(cluster.usages()).containsExactly(1);
                assertThat(cluster.confidence()).isEqualTo(0.95);
            });

            var clusteringRequest = requests.element();
            assertThat(clusteringRequest.path()).isEqualTo("/v1/induce");
            assertThat(clusteringRequest.body().path("new_sense_mode").asString("")).isEqualTo(expectedMode);
            assertThat(clusteringRequest.body().path("model").asString()).isEqualTo(expectedClusteringModel);

            if (expectedDefinitionModel == null) {
                assertThatThrownBy(() -> client.define(modelId, senseInput)).isInstanceOf(ConflictException.class);
                assertThat(requests).hasSize(1);
            } else {
                assertThat(client.define(modelId, senseInput).definition()).isEqualTo("Precizēts skaidrojums");
                assertThat(requests).extracting(ReceivedRequest::path).containsExactly("/v1/induce", "/v1/define");
                assertThat(requests).extracting(request -> request.body().path("model").asString())
                        .containsExactly(expectedClusteringModel, expectedDefinitionModel);
            }

            assertThat(requests).allSatisfy(request -> {
                assertThat(request.method()).isEqualTo("POST");
                assertThat(request.authorization()).isEqualTo("Bearer test-key");
                assertThat(request.body().at("/usages/0").asString()).isEqualTo(usage);
                assertThat(request.body().at("/senses/0/gloss").asString()).isEqualTo("neliels grauzējs");
            });
        } finally {
            client.close();
            server.stop(0);
        }
    }

    private record ReceivedRequest(String path, String method, String authorization, JsonNode body) {
    }
}
