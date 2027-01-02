package lv.tezaurs.tip.common.web;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Optional;
import lv.tezaurs.tip.common.error.ConflictException;
import org.springframework.stereotype.Service;

// Reads the linguist's username from the Authorization header.
// The authentication proxy has already checked the login and passes the header on,
// so TIPS only takes the username from it and ignores the password.
@Service
public class ProxyUsernameResolver {
    private static final String BASIC_PREFIX = "Basic ";

    public String requireUsername(String authorization) {
        return usernameFrom(authorization)
                .orElseThrow(() -> new ConflictException("Lai veiktu šo darbību, jāpiesakās."));
    }

    public Optional<String> usernameFrom(String authorization) {
        if (authorization == null
                || !authorization.regionMatches(true, 0, BASIC_PREFIX, 0, BASIC_PREFIX.length())) {
            return Optional.empty();
        }

        try {
            String credentials = new String(
                    Base64.getDecoder().decode(authorization.substring(BASIC_PREFIX.length()).trim()),
                    StandardCharsets.ISO_8859_1);

            int separator = credentials.indexOf(':');
            if (separator <= 0) {
                return Optional.empty();
            }

            String username = credentials.substring(0, separator);
            return username.isBlank() ? Optional.empty() : Optional.of(username);

        } catch (IllegalArgumentException exception) {
            return Optional.empty();
        }
    }
}
