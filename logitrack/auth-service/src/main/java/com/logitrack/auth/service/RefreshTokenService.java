package com.logitrack.auth.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.UUID;

import com.logitrack.auth.config.JwtProperties;
import com.logitrack.auth.entity.RefreshToken;
import com.logitrack.auth.exception.InvalidTokenException;
import com.logitrack.auth.repository.RefreshTokenRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Manages opaque, single-use refresh tokens. Tokens are rotated on every refresh and, when an
 * already used token is presented again, every session of that user is revoked (reuse detection).
 */
@Service
public class RefreshTokenService {

    private static final Logger log = LoggerFactory.getLogger(RefreshTokenService.class);
    private static final int TOKEN_BYTES = 32;

    private final RefreshTokenRepository repository;
    private final JwtProperties properties;
    private final Clock clock;
    private final SecureRandom secureRandom = new SecureRandom();

    public RefreshTokenService(RefreshTokenRepository repository, JwtProperties properties, Clock clock) {
        this.repository = repository;
        this.properties = properties;
        this.clock = clock;
    }

    /**
     * Creates and persists a refresh token for the user.
     *
     * @return the raw token, which is only ever available at this moment
     */
    @Transactional
    public String issue(UUID userId) {
        byte[] bytes = new byte[TOKEN_BYTES];
        secureRandom.nextBytes(bytes);
        String rawToken = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);

        Instant now = clock.instant();
        repository.save(new RefreshToken(hash(rawToken), userId, now, now.plus(properties.refreshTokenTtl())));
        return rawToken;
    }

    /**
     * Validates the token and revokes it so it cannot be used again.
     *
     * @return the id of the user the token belongs to
     */
    @Transactional(noRollbackFor = InvalidTokenException.class)
    public UUID consume(String rawToken) {
        RefreshToken token = repository.findByTokenHash(hash(rawToken))
                .orElseThrow(() -> new InvalidTokenException("Invalid refresh token"));

        if (token.isRevoked()) {
            log.warn("Revoked refresh token reused for user {}; revoking all of its sessions", token.getUserId());
            repository.revokeAllByUserId(token.getUserId());
            throw new InvalidTokenException("Invalid refresh token");
        }
        if (token.isExpired(clock.instant())) {
            throw new InvalidTokenException("Refresh token expired");
        }

        token.revoke();
        repository.save(token);
        return token.getUserId();
    }

    /**
     * Revokes the token if it exists. Unknown tokens are ignored so logout stays idempotent.
     */
    @Transactional
    public void revoke(String rawToken) {
        repository.findByTokenHash(hash(rawToken)).ifPresent(token -> {
            token.revoke();
            repository.save(token);
        });
    }

    static String hash(String rawToken) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(rawToken.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 is not available", ex);
        }
    }
}
