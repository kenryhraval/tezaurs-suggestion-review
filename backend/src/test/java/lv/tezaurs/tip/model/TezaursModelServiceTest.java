package lv.tezaurs.tip.model.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.LinkedBlockingQueue;
import lv.tezaurs.tip.model.dto.ModelOptionResponse;
import lv.tezaurs.tip.model.dto.SenseRequestForModel.SenseContext;
import lv.tezaurs.tip.model.dto.SenseRequestForModel;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class TezaursModelServiceTest {
    private final JsonMapper json = JsonMapper.builder().build();

    @Test
    void discoversAvailableModelsForEachTaskAndSendsTheirIdsUpstream() throws Exception {
        var requests = new LinkedBlockingQueue<ReceivedRequest>();
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/", exchange -> {
            try (exchange) {
                String path = exchange.getRequestURI().getPath();
                requests.add(new ReceivedRequest(path, exchange.getRequestMethod(),
                        exchange.getRequestHeaders().getFirst("Authorization"), "GET".equals(exchange.getRequestMethod()) ? null : json.readTree(exchange.getRequestBody())));

                String body = switch (path) {
                    case "/v1/models" -> """
                            {
                              "induce": [
                                {"id": "alternate", "about": "Another option", "available": true, "default": false},
                                {"id": "cluster-v2", "about": "Primary option", "available": true, "default": true},
                                {"id": "offline", "about": "Unavailable", "available": false, "default": false}
                              ],
                              "define": [
                                {"id": "define-v2", "about": "Definition option", "available": true, "default": true}
                              ]
                            }
                            """;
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
            var clusteringModels = client.getClusteringModels();
            var definitionModels = client.getDefinitionModels();
            assertThat(clusteringModels).extracting(ModelOptionResponse::id).containsExactly("cluster-v2", "alternate");
            assertThat(definitionModels).extracting(ModelOptionResponse::id).containsExactly("define-v2");
            assertThat(requests).hasSize(2).allSatisfy(request -> {
                assertThat(request.path()).isEqualTo("/v1/models");
                assertThat(request.method()).isEqualTo("GET");
                assertThat(request.authorization()).isEqualTo("Bearer test-key");
            });
            requests.clear();

            String usage = "Noklikšķini ar «peli».";
            var context = new SenseContext("neliels grauzējs", null, List.of());
            var senseInput = new SenseRequestForModel("pele", List.of(usage), List.of(context));
            var clustering = client.cluster(clusteringModels.getFirst().id(), senseInput);

            assertThat(clustering.senses()).singleElement().satisfies(cluster -> {
                assertThat(cluster.definition()).isEqualTo("Skaidrojums");
                assertThat(cluster.usages()).containsExactly(1);
                assertThat(cluster.confidence()).isEqualTo(0.95);
            });

            assertThat(client.define(definitionModels.getFirst().id(), senseInput).definition())
                    .isEqualTo("Precizēts skaidrojums");
            assertThat(requests).extracting(ReceivedRequest::path).containsExactly("/v1/induce", "/v1/define");
            assertThat(requests).extracting(request -> request.body().path("model").asString())
                    .containsExactly("cluster-v2", "define-v2");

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
