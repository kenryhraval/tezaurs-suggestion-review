package lv.tezaurs.tip.l1;

import io.cucumber.spring.CucumberContextConfiguration;
import lv.tezaurs.tip.MainApp;
import lv.tezaurs.tip.suggestion.job.SuggestionImportJob;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.testcontainers.postgresql.PostgreSQLContainer;

@CucumberContextConfiguration
@AutoConfigureRestTestClient
@SpringBootTest(classes = {MainApp.class, TestEnvironment.DatabaseConfiguration.class},
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
public class TestEnvironment {
    // A background import would race with the per-scenario TRUNCATE; scenarios run the import themselves.
    @MockitoBean
    SuggestionImportJob suggestionImportJob;

    @TestConfiguration(proxyBeanMethods = false)
    static class DatabaseConfiguration {
        @Bean
        @ServiceConnection
        PostgreSQLContainer postgres() {
            return new PostgreSQLContainer("postgres:18-alpine").withInitScript("fixtures/legacy-schema.sql");
        }
    }
}
