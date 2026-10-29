package com.logitrack.user.support;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.UUID;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;

/**
 * Builds HS256 tokens that look like the ones issued by the auth-service.
 */
public final class TestTokens {

    public static final String SECRET = "unit-test-secret-with-more-than-32-characters";
    public static final String ISSUER = "logitrack-auth";

    private TestTokens() {
    }

    public static String forRole(UUID userId, String role) {
        return create(SECRET, ISSUER, userId, List.of(role), Instant.now().plusSeconds(600));
    }

    public static String expired(UUID userId, String role) {
        return create(SECRET, ISSUER, userId, List.of(role), Instant.now().minusSeconds(600));
    }

    public static String signedWithAnotherSecret(UUID userId, String role) {
        return create("another-secret-that-is-also-longer-than-32-chars", ISSUER, userId, List.of(role),
                Instant.now().plusSeconds(600));
    }

    private static String create(String secret, String issuer, UUID userId, List<String> roles, Instant expiresAt) {
        try {
            JWTClaimsSet claims = new JWTClaimsSet.Builder()
                    .issuer(issuer)
                    .subject(userId.toString())
                    .claim("name", "Test User")
                    .claim("email", "test@logitrack.com")
                    .claim("roles", roles)
                    .issueTime(Date.from(Instant.now().minusSeconds(1200)))
                    .expirationTime(Date.from(expiresAt))
                    .build();
            SignedJWT jwt = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), claims);
            jwt.sign(new MACSigner(secret.getBytes(StandardCharsets.UTF_8)));
            return jwt.serialize();
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }
}
