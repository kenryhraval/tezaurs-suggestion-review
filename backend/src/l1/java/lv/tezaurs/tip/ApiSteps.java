package lv.tezaurs.tip.l1;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.cucumber.java.After;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import java.util.List;
import org.json.JSONException;
import org.skyscreamer.jsonassert.JSONAssert;
import org.skyscreamer.jsonassert.JSONCompareMode;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.client.RestTestClient;

public class ApiSteps {
    private static final List<String> TEZAURS_TABLES = List.of(
            "dict.entries", "dict.lexemes", "dict.senses", "dict.examples", "dict.entry_types",
            "dict.lexeme_roles", "dict.paradigms", "dict.sources", "dict.source_links", "incubator.suggestions");

    @Autowired
    private RestTestClient client;
    @Autowired
    private JdbcTemplate jdbc;

    private int status;
    private String body;
    private List<String> tezaursSnapshot;

    // After each scenario: the API must not have changed the read-only Tēzaurs tables
    @After
    public void assertTezaursDataUnchanged() {
        if (tezaursSnapshot != null) {
            assertEquals(tezaursSnapshot, snapshotTezaursData(), "The API changed read-only Tēzaurs data");
        }
    }

    @When("I GET {string}")
    public void sendGetRequest(String path) {
        sendRequest(HttpMethod.GET, path, null);
    }

    @When("I POST {string} with:")
    public void sendPostRequest(String path, String requestBody) {
        sendRequest(HttpMethod.POST, path, requestBody);
    }

    @When("I PUT {string} with:")
    public void sendPutRequest(String path, String requestBody) {
        sendRequest(HttpMethod.PUT, path, requestBody);
    }

    @When("I DELETE {string}")
    public void sendDeleteRequest(String path) {
        sendRequest(HttpMethod.DELETE, path, null);
    }

    @Then("the response status is {int}")
    public void assertResponseStatus(int expected) {
        assertEquals(expected, status, body);
    }

    @Then("GET {string} returns {int}")
    public void assertGetResponseStatus(String path, int expected) {
        sendGetRequest(path);
        assertResponseStatus(expected);
    }

    // Fields missing from the expected JSON are ignored; arrays must match in length and order.
    @Then("the response contains:")
    public void assertResponseContains(String expected) throws JSONException {
        JSONAssert.assertEquals(expected, body, JSONCompareMode.STRICT_ORDER);
    }

    // Helpers

    // Every table row as JSON, so any change made by the API is visible in the comparison
    private List<String> snapshotTezaursData() {
        return TEZAURS_TABLES.stream()
                .flatMap(table -> jdbc.queryForList(
                        "SELECT row_to_json(record)::text FROM " + table + " record ORDER BY id", String.class)
                        .stream().map(row -> table + " " + row))
                .toList();
    }

    // Sends the request as the test user and keeps its status and body for the Then steps; the first request also
    // takes the Tēzaurs snapshot
    private void sendRequest(HttpMethod method, String path, String requestBody) {
        if (tezaursSnapshot == null) {
            tezaursSnapshot = snapshotTezaursData();
        }
        var request = client.method(method).uri(path).headers(headers -> headers.setBasicAuth("redaktors", "test"));
        if (requestBody != null) {
            request.contentType(MediaType.APPLICATION_JSON).body(requestBody);
        }
        var result = request.exchange().returnResult(String.class);
        status = result.getStatus().value();
        body = result.getResponseBody();
    }
}
