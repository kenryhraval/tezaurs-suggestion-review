package lv.tezaurs.tip.common.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.context.support.GenericApplicationContext;
import org.springframework.core.env.MapPropertySource;

class DatabaseUrlInitializerTest {

    @Test
    void rejectsMissingDatabaseUrl() {
        try (GenericApplicationContext context = new GenericApplicationContext()) {
            context.getEnvironment().getPropertySources().addFirst(new MapPropertySource(
                    "test", Map.of("DB_URL", "")));

            var initializer = new DatabaseUrlInitializer();

            assertThatThrownBy(() -> initializer.initialize(context))
                    .isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Test
    void addsDatasourcePropertiesToTheApplicationEnvironment() {
        try (GenericApplicationContext context = new GenericApplicationContext()) {
            context.getEnvironment().getPropertySources().addFirst(new MapPropertySource(
                    "test", Map.of("DB_URL", "postgres://user:pwd@127.0.0.1:5432/beta_dv")));

            new DatabaseUrlInitializer().initialize(context);

            assertThat(context.getEnvironment().getProperty("spring.datasource.url"))
                    .isEqualTo("jdbc:postgresql://127.0.0.1:5432/beta_dv");
            assertThat(context.getEnvironment().getProperty("spring.datasource.username"))
                    .isEqualTo("user");
            assertThat(context.getEnvironment().getProperty("spring.datasource.password"))
                    .isEqualTo("pwd");
        }
    }

    @Test
    void preservesQueryAndDecodesCredentials() {
        DatabaseUrlInitializer.DatabaseConnection connection = DatabaseUrlInitializer.parse(
                "postgresql://review%40user:p%3Ass+word@db.example.lv/review?sslmode=require");

        assertThat(connection.jdbcUrl())
                .isEqualTo("jdbc:postgresql://db.example.lv/review?sslmode=require");
        assertThat(connection.username()).isEqualTo("review@user");
        assertThat(connection.password()).isEqualTo("p:ss+word");
    }

    // Another database, no credentials, no database name
    @ParameterizedTest
    @ValueSource(strings = {
            "mysql://user:pwd@localhost/review",
            "postgres://localhost/review",
            "postgres://user:pwd@localhost"})
    void rejectsUnsupportedOrIncompleteUrls(String url) {
        assertThatThrownBy(() -> DatabaseUrlInitializer.parse(url))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
