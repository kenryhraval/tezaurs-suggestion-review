package lv.tezaurs.tip.model.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import lv.tezaurs.tip.common.error.SenseModelException;
import lv.tezaurs.tip.model.dto.DefinitionRequestForModel;
import lv.tezaurs.tip.model.dto.SenseRequestForModel;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class CommercialModelHttpTest {
    private static final SenseRequestForModel CLUSTERING_INPUT =
            new SenseRequestForModel("vārds", List.of("Vārds teikumā."), List.of());

    private CommercialModelService service;
    private final JsonMapper json = JsonMapper.builder().build();
    private HttpServer server;
    private volatile JsonNode receivedRequest;
    private volatile String receivedAuthorization;
    private volatile int responseStatus = 200;
    private volatile String responseBody;

    @BeforeEach
    void startModelServer() throws Exception {
        responseBody = createCompletionResponse("stop", """
                {
                  "senses": [
                    {
                      "id": "J1",
                      "kind": "new",
                      "definition": "Skaidrojums",
                      "usages": [1]
                    }
                  ],
                  "noise": []
                }
                """);

        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/chat/completions", exchange -> {
            receivedRequest = json.readTree(exchange.getRequestBody().readAllBytes());
            receivedAuthorization = exchange.getRequestHeaders().getFirst("Authorization");

            byte[] response = responseBody.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(responseStatus, response.length);
            exchange.getResponseBody().write(response);
            exchange.close();
        });
        server.start();

        String baseUrl = "http://127.0.0.1:" + server.getAddress().getPort() + "/v1/";
        service = new CommercialModelService(baseUrl, "", baseUrl, "test-token");
    }

    @AfterEach
    void stopModelServer() {
        service.close();
        server.stop(0);
    }

    @Test
    void sendsThePromptAndJsonInputAndParsesTheAnswer() {
        var result = service.cluster(null, CLUSTERING_INPUT);

        assertThat(receivedRequest.path("model").asString()).isEqualTo("gemini-3.5-flash-lite");
        assertThat(receivedRequest.at("/response_format/type").asString()).isEqualTo("json_object");
        assertThat(receivedRequest.at("/messages/0/role").asString()).isEqualTo("system");
        assertThat(receivedRequest.at("/messages/0/content").asString()).startsWith("Cluster the supplied Latvian usages");
        assertThat(receivedRequest.at("/messages/1/role").asString()).isEqualTo("user");
        var sentInput = json.readTree(receivedRequest.at("/messages/1/content").asString());
        assertThat(sentInput).isEqualTo(json.readTree("""
                {
                  "lemma": "vārds",
                  "usages": ["Vārds teikumā."],
                  "senses": []
                }
                """));
        assertThat(receivedAuthorization).isNull();

        assertThat(result.senses()).singleElement().satisfies(cluster -> {
            assertThat(cluster.definition()).isEqualTo("Skaidrojums");
            assertThat(cluster.usages()).containsExactly(1);
        });
    }

    @Test
    void requestsADefinitionUsingTheSelectedModelAndCredentials() {
        responseBody = createCompletionResponse("stop", """
                {"definition": "Precizēts skaidrojums"}
                """);
        var target = new DefinitionRequestForModel.Sense("Sākotnējais skaidrojums", List.of("Vārds teikumā."));
        var input = new DefinitionRequestForModel("vārds", target, List.of());

        var definition = service.define("groq-gpt-oss", input);

        assertThat(receivedRequest.path("model").asString()).isEqualTo("openai/gpt-oss-120b");
        assertThat(receivedAuthorization).isEqualTo("Bearer test-token");
        assertThat(receivedRequest.at("/messages/0/content").asString()).startsWith("Write one concise Latvian dictionary definition");
        var sentInput = json.readTree(receivedRequest.at("/messages/1/content").asString());
        assertThat(sentInput).isEqualTo(json.readTree("""
                {
                  "term": "vārds",
                  "sense": {
                    "description": "Sākotnējais skaidrojums",
                    "examples": ["Vārds teikumā."]
                  },
                  "otherSenses": []
                }
                """));
        assertThat(definition.definition()).isEqualTo("Precizēts skaidrojums");
    }

    @Test
    void convertsHttpFailuresToAnApplicationErrorWithoutExposingProviderContent() {
        responseStatus = 429;
        responseBody = "private provider details";

        assertThatThrownBy(() -> service.cluster(null, CLUSTERING_INPUT))
                .isInstanceOf(SenseModelException.class).hasMessageNotContaining(responseBody);
    }

    @Test
    void rejectsTruncatedCompletionsEvenWhenTheirJsonIsValid() {
        responseBody = createCompletionResponse("length", """
                {"senses": [], "noise": []}
                """);

        assertThatThrownBy(() -> service.cluster(null, CLUSTERING_INPUT))
                .isInstanceOf(SenseModelException.class);
    }

    @Test
    void rejectsInvalidGeneratedJson() {
        responseBody = createCompletionResponse("stop", "not-json");

        assertThatThrownBy(() -> service.cluster(null, CLUSTERING_INPUT))
                .isInstanceOf(SenseModelException.class);
    }

    private String createCompletionResponse(String finishReason, String content) {
        var choice = Map.of(
                "finish_reason", finishReason,
                "message", Map.of("content", content)
        );
        return json.writeValueAsString(Map.of("choices", List.of(choice)));
    }
}
