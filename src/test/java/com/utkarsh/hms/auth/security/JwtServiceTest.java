package com.utkarsh.hms.auth.security;

import com.utkarsh.hms.common.Role;
import com.utkarsh.hms.config.AppProperties;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The token is the only thing a stateless API trusts, so the checks here are that
 * claims survive a round trip and that anything forged, altered or stale is
 * rejected with a null rather than an exception leaking to the caller.
 */
class JwtServiceTest {

    private static final String SECRET = "0123456789abcdef0123456789abcdef-256-bit-test-key";
    private static final String OTHER_SECRET = "ffffffffffffffffffffffffffffffff-another-test-key";

    @Test
    @DisplayName("a token carries the user id, email and role back")
    void roundTripsClaims() {
        JwtService jwtService = service(SECRET, 15);
        AuthPrincipal principal = new AuthPrincipal(42L, "doctor@example.com", Role.DOCTOR);

        AuthPrincipal parsed = jwtService.parse(jwtService.issueAccessToken(principal));

        assertThat(parsed).isNotNull();
        assertThat(parsed.userId()).isEqualTo(42L);
        assertThat(parsed.email()).isEqualTo("doctor@example.com");
        assertThat(parsed.role()).isEqualTo(Role.DOCTOR);
        assertThat(parsed.hasRole(Role.DOCTOR)).isTrue();
    }

    @Test
    @DisplayName("a token signed with a different secret is rejected")
    void rejectsForeignSignature() {
        String token = service(SECRET, 15).issueAccessToken(new AuthPrincipal(1L, "a@example.com", Role.PATIENT));

        assertThat(service(OTHER_SECRET, 15).parse(token)).isNull();
    }

    @Test
    @DisplayName("a tampered payload is rejected")
    void rejectsTamperedPayload() {
        JwtService jwtService = service(SECRET, 15);
        String token = jwtService.issueAccessToken(new AuthPrincipal(1L, "patient@example.com", Role.PATIENT));
        String[] parts = token.split("\\.");
        // "PATIENT" and "ADMIN" are the same length, so a swap keeps the token well-formed
        String forged = parts[0] + "." + java.util.Base64.getUrlEncoder().withoutPadding()
                .encodeToString((new String(java.util.Base64.getUrlDecoder().decode(parts[1]))
                        .replace("PATIENT", "ADMIN")).getBytes(java.nio.charset.StandardCharsets.UTF_8)) + "." + parts[2];

        assertThat(jwtService.parse(forged)).isNull();
    }

    @Test
    @DisplayName("an expired token is rejected")
    void rejectsExpiredToken() {
        JwtService jwtService = service(SECRET, -5);
        String token = jwtService.issueAccessToken(new AuthPrincipal(1L, "a@example.com", Role.RECEPTIONIST));

        assertThat(service(SECRET, -5).parse(token)).isNull();
    }

    @Test
    @DisplayName("junk that is not a JWT is rejected, not thrown")
    void rejectsGarbage() {
        assertThat(service(SECRET, 15).parse("not-a-token")).isNull();
        assertThat(service(SECRET, 15).parse(null)).isNull();
    }

    @Test
    @DisplayName("the ttl advertised to the client matches the configured minutes")
    void advertisesAccessTtl() {
        assertThat(service(SECRET, 15).accessExpiresInSeconds()).isEqualTo(900);
    }

    @Test
    @DisplayName("a secret too short for HS256 stops the app from starting")
    void refusesWeakSecret() {
        assertThatThrownBy(() -> service("too-short", 15))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("JWT_SECRET must be at least 32 characters for HS256");
    }

    @Test
    @DisplayName("the prod profile must be given a secret; only dev may invent one")
    void prodNeedsASecret() {
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles("prod");

        assertThatThrownBy(() -> new JwtService(new AppProperties("Asia/Kolkata", null, null), environment))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("JWT_SECRET must be set in the prod profile");
    }

    @Test
    @DisplayName("dev without a secret still starts, on an ephemeral key")
    void devFallsBackToEphemeralKey() {
        JwtService jwtService = new JwtService(new AppProperties("Asia/Kolkata", null, null), new MockEnvironment());
        AuthPrincipal principal = new AuthPrincipal(3L, "admin@example.com", Role.ADMIN);

        assertThat(jwtService.parse(jwtService.issueAccessToken(principal))).isEqualTo(principal);
    }

    private static JwtService service(String secret, long accessMinutes) {
        AppProperties properties = new AppProperties("Asia/Kolkata", null,
                new AppProperties.Jwt(secret, accessMinutes, 7));
        return new JwtService(properties, new MockEnvironment());
    }
}
