package lv.tezaurs.tip.common.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import lv.tezaurs.tip.common.error.ConflictException;
import org.junit.jupiter.api.Test;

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

    @Test
    void rejectsMissingOrMalformedCredentials() {
        assertThat(service.usernameFrom(null)).isEmpty();
        assertThat(service.usernameFrom("Bearer token")).isEmpty();
        assertThat(service.usernameFrom("Basic not-base64")).isEmpty();
        assertThat(service.usernameFrom(createBasicAuthorizationHeader("   ", "secret"))).isEmpty();
        assertThat(service.usernameFrom("Basic " + Base64.getEncoder().encodeToString(
                "missing-separator".getBytes(StandardCharsets.ISO_8859_1)))).isEmpty();
        assertThatThrownBy(() -> service.requireUsername(null)).isInstanceOf(ConflictException.class);
        assertThatThrownBy(() -> service.requireUsername("Basic not-base64"))
                .isInstanceOf(ConflictException.class);
    }

    private static String createBasicAuthorizationHeader(String username, String password) {
        String credentials = username + ":" + password;
        return "Basic " + Base64.getEncoder().encodeToString(
                credentials.getBytes(StandardCharsets.ISO_8859_1));
    }
}
