package lv.tezaurs.tip.l1;

import io.cucumber.java.Before;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.When;
import java.sql.Types;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lv.tezaurs.tip.suggestion.service.SuggestionService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.SqlParameterValue;

public class DataSteps {
    // The app sets these timestamps itself, so rows that a test inserts directly need them too.
    private static final String TIMESTAMP = "2026-01-01T00:00:00Z";
    private static final Set<String> TABLES_WITH_CREATED_AT = Set.of(
            "review.reviews", "review.review_suggestions", "review.entries",
            "review.lexemes", "review.senses", "review.examples");
    private static final Set<String> TABLES_WITH_UPDATED_AT = Set.of(
            "review.reviews", "review.entries", "review.lexemes", "review.senses");

    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private SuggestionService suggestionService;

    // Every scenario starts with empty tables and the one entry type Tēzaurs requires
    @Before
    public void resetScenarioData() {
        jdbc.execute("""
                TRUNCATE review.reviews, incubator.suggestions, dict.entries, dict.lexemes, dict.senses,
                    dict.examples, dict.entry_types, dict.lexeme_roles, dict.paradigms,
                    dict.sources, dict.source_links CASCADE;
                INSERT INTO dict.entry_types (id, name) VALUES (1, 'word');
                """);
    }

    @Given("the table {string} contains:")
    public void insertRows(String table, List<Map<String, String>> rows) {
        for (Map<String, String> row : rows) {
            Map<String, String> values = withTimestamps(table, row);
            String columns = String.join(", ", values.keySet());
            String placeholders = String.join(", ", Collections.nCopies(values.size(), "?"));
            Object[] parameters = values.values().stream()
                    .map(value -> new SqlParameterValue(Types.OTHER, value)) // PostgreSQL converts the text
                    .toArray();
            jdbc.update("INSERT INTO " + table + " (" + columns + ") VALUES (" + placeholders + ")", parameters);
        }
    }

    @When("the scheduled import has run")
    public void runScheduledImport() {
        suggestionService.importSuggestions();
    }

    // Helpers

    // The row with created_at and updated_at added where the table has them
    private static Map<String, String> withTimestamps(String table, Map<String, String> row) {
        Map<String, String> values = new LinkedHashMap<>(row);
        if (TABLES_WITH_CREATED_AT.contains(table)) {
            values.putIfAbsent("created_at", TIMESTAMP);
        }
        if (TABLES_WITH_UPDATED_AT.contains(table)) {
            values.putIfAbsent("updated_at", TIMESTAMP);
        }
        return values;
    }
}
