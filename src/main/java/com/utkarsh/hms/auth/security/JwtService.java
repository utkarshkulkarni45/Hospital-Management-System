package com.utkarsh.hms.auth.security;

import com.utkarsh.hms.common.Role;
import com.utkarsh.hms.config.AppProperties;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.Date;

@Service
public class JwtService {

    private static final Logger log = LoggerFactory.getLogger(JwtService.class);
    private static final String ROLE_CLAIM = "role";
    private static final String EMAIL_CLAIM = "email";

    private final SecretKey key;
    private final Duration accessTtl;

    public JwtService(AppProperties properties, Environment environment) {
        this.key = resolveKey(properties.jwt().secret(), environment);
        this.accessTtl = Duration.ofMinutes(properties.jwt().accessTokenMinutes());
    }

    public String issueAccessToken(AuthPrincipal principal) {
        Instant now = Instant.now();
        return Jwts.builder()
                .subject(String.valueOf(principal.userId()))
                .claim(ROLE_CLAIM, principal.role().name())
                .claim(EMAIL_CLAIM, principal.email())
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plus(accessTtl)))
                .signWith(key, Jwts.SIG.HS256)
                .compact();
    }

    /** Returns null instead of throwing so the filter can treat a bad token as anonymous. */
    public AuthPrincipal parse(String token) {
        try {
            Claims claims = Jwts.parser()
                    .verifyWith(key)
                    .build()
                    .parseSignedClaims(token)
                    .getPayload();
            return new AuthPrincipal(
                    Long.valueOf(claims.getSubject()),
                    claims.get(EMAIL_CLAIM, String.class),
                    Role.valueOf(claims.get(ROLE_CLAIM, String.class)));
        } catch (JwtException | IllegalArgumentException | NullPointerException ex) {
            log.debug("Rejected access token: {}", ex.getMessage());
            return null;
        }
    }

    public long accessExpiresInSeconds() {
        return accessTtl.toSeconds();
    }

    private static SecretKey resolveKey(String configured, Environment environment) {
        boolean production = Arrays.asList(environment.getActiveProfiles()).contains("prod");
        if (configured != null && !configured.isBlank()) {
            byte[] bytes = configured.getBytes(java.nio.charset.StandardCharsets.UTF_8);
            if (bytes.length < 32) {
                throw new IllegalStateException("JWT_SECRET must be at least 32 characters for HS256");
            }
            return Keys.hmacShaKeyFor(bytes);
        }
        if (production) {
            throw new IllegalStateException("JWT_SECRET must be set in the prod profile");
        }
        // Dev only: a random key keeps the app runnable with no setup, and simply
        // invalidates everyone's tokens on restart.
        log.warn("No JWT_SECRET configured, generated an ephemeral development key");
        byte[] random = new byte[32];
        new SecureRandom().nextBytes(random);
        return Keys.hmacShaKeyFor(random);
    }
}
