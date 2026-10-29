package com.logitrack.auth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;

import com.logitrack.auth.config.JwtProperties;
import com.logitrack.auth.dto.UserInfo;
import com.nimbusds.jose.crypto.MACVerifier;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import org.junit.jupiter.api.Test;

class JwtServiceTest {

    private static final String SECRET = "unit-test-secret-with-more-than-32-characters";
    private static final Instant NOW = Instant.parse("2026-01-01T10:00:00Z");

    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
    private final JwtProperties properties =
            new JwtProperties(SECRET, "logitrack-auth", Duration.ofMinutes(30), Duration.ofDays(7));
    private final JwtService jwtService = new JwtService(properties, clock);

    @Test
    void generatesATokenSignedWithTheSharedSecret() throws Exception {
        UserInfo user = new UserInfo(UUID.randomUUID(), "Rui Lima", "rui@logitrack.com", "ENTREGADOR");

        JwtService.IssuedToken token = jwtService.generateAccessToken(user);

        SignedJWT jwt = SignedJWT.parse(token.value());
        assertThat(jwt.verify(new MACVerifier(SECRET.getBytes(StandardCharsets.UTF_8)))).isTrue();
        assertThat(jwt.getHeader().getAlgorithm().getName()).isEqualTo("HS256");

        JWTClaimsSet claims = jwt.getJWTClaimsSet();
        assertThat(claims.getSubject()).isEqualTo(user.id().toString());
        assertThat(claims.getIssuer()).isEqualTo("logitrack-auth");
        assertThat(claims.getStringClaim("email")).isEqualTo("rui@logitrack.com");
        assertThat(claims.getStringClaim("name")).isEqualTo("Rui Lima");
        assertThat(claims.getStringListClaim("roles")).containsExactly("ENTREGADOR");
        assertThat(claims.getIssueTime().toInstant()).isEqualTo(NOW);
        assertThat(claims.getExpirationTime().toInstant()).isEqualTo(NOW.plus(Duration.ofMinutes(30)));
    }

    @Test
    void reportsHowManySecondsTheTokenLivesFor() {
        UserInfo user = new UserInfo(UUID.randomUUID(), "Admin", "admin@logitrack.com", "ADMIN");

        assertThat(jwtService.generateAccessToken(user).expiresInSeconds()).isEqualTo(1800);
    }

    @Test
    void rejectsSecretsShorterThan256Bits() {
        JwtProperties weak = new JwtProperties("too-short", "logitrack-auth", Duration.ofMinutes(5), Duration.ofDays(1));

        assertThatThrownBy(() -> new JwtService(weak, clock)).isInstanceOf(IllegalStateException.class);
    }
}
