package lv.tezaurs.tip.common.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import lv.tezaurs.tip.common.error.ConflictException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

class ProxyUsernameResolverTest {
    private final ProxyUsernameResolver service = new ProxyUsernameResolver();

    @Test
    void extractsTheBasicAuthUsername() {
        assertThat(service.usernameFrom(createBasicAuthorizationHeader("henrijs", "secret")))
                .contains("henrijs");
        assertThat(service.requireUsername(createBasicAuthorizationHeader("henrijs", "secret")))
                .isEqualTo("henrijs");
    }

    @Test
    void allowsColonsInThePassword() {
        assertThat(service.usernameFrom(createBasicAuthorizationHeader("henrijs", "secret:with:colons")))
                .contains("henrijs");
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {
            "Bearer token",
            "Basic not-base64",
            "Basic ICAgOnNlY3JldA==",           // "   :secret", a blank username
            "Basic bWlzc2luZy1zZXBhcmF0b3I="})  // "missing-separator", no colon
    void rejectsMissingOrMalformedCredentials(String header) {
        assertThat(service.usernameFrom(header)).isEmpty();
        assertThatThrownBy(() -> service.requireUsername(header))
                .isInstanceOf(ConflictException.class);
    }

    // Helpers

    // An HTTP Basic Authorization header, as the proxy sends it
    private static String createBasicAuthorizationHeader(String username, String password) {
        String credentials = username + ":" + password;
        return "Basic " + Base64.getEncoder().encodeToString(
                credentials.getBytes(StandardCharsets.ISO_8859_1));
    }
}
