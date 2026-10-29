package com.logitrack.auth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import com.logitrack.auth.config.JwtProperties;
import com.logitrack.auth.entity.RefreshToken;
import com.logitrack.auth.exception.InvalidTokenException;
import com.logitrack.auth.repository.RefreshTokenRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class RefreshTokenServiceTest {

    private static final Instant NOW = Instant.parse("2026-01-01T10:00:00Z");
    private static final UUID USER_ID = UUID.randomUUID();

    @Mock
    private RefreshTokenRepository repository;

    private RefreshTokenService service;

    @BeforeEach
    void setUp() {
        JwtProperties properties = new JwtProperties(
                "unit-test-secret-with-more-than-32-characters", "logitrack-auth",
                Duration.ofMinutes(30), Duration.ofDays(7));
        service = new RefreshTokenService(repository, properties, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    void issueStoresOnlyTheHashOfTheToken() {
        String raw = service.issue(USER_ID);

        ArgumentCaptor<RefreshToken> captor = ArgumentCaptor.forClass(RefreshToken.class);
        verify(repository).save(captor.capture());
        RefreshToken saved = captor.getValue();
        assertThat(raw).isNotBlank();
        assertThat(saved.getTokenHash()).isEqualTo(RefreshTokenService.hash(raw)).isNotEqualTo(raw);
        assertThat(saved.getUserId()).isEqualTo(USER_ID);
        assertThat(saved.getExpiresAt()).isEqualTo(NOW.plus(Duration.ofDays(7)));
        assertThat(saved.isRevoked()).isFalse();
    }

    @Test
    void issueGeneratesDifferentTokensEveryTime() {
        assertThat(service.issue(USER_ID)).isNotEqualTo(service.issue(USER_ID));
    }

    @Test
    void consumeRevokesTheTokenAndReturnsItsOwner() {
        RefreshToken token = new RefreshToken(RefreshTokenService.hash("raw"), USER_ID, NOW, NOW.plusSeconds(60));
        when(repository.findByTokenHash(RefreshTokenService.hash("raw"))).thenReturn(Optional.of(token));

        UUID userId = service.consume("raw");

        assertThat(userId).isEqualTo(USER_ID);
        assertThat(token.isRevoked()).isTrue();
        verify(repository).save(token);
    }

    @Test
    void consumeRejectsUnknownTokens() {
        when(repository.findByTokenHash(RefreshTokenService.hash("unknown"))).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.consume("unknown")).isInstanceOf(InvalidTokenException.class);
    }

    @Test
    void consumeRejectsExpiredTokens() {
        RefreshToken token = new RefreshToken(RefreshTokenService.hash("old"), USER_ID, NOW.minusSeconds(600),
                NOW.minusSeconds(1));
        when(repository.findByTokenHash(RefreshTokenService.hash("old"))).thenReturn(Optional.of(token));

        assertThatThrownBy(() -> service.consume("old"))
                .isInstanceOf(InvalidTokenException.class)
                .hasMessageContaining("expired");
        verify(repository, never()).save(any());
    }

    @Test
    void reusingARevokedTokenRevokesEverySessionOfTheUser() {
        RefreshToken token = new RefreshToken(RefreshTokenService.hash("used"), USER_ID, NOW, NOW.plusSeconds(60));
        token.revoke();
        when(repository.findByTokenHash(RefreshTokenService.hash("used"))).thenReturn(Optional.of(token));

        assertThatThrownBy(() -> service.consume("used")).isInstanceOf(InvalidTokenException.class);

        verify(repository).revokeAllByUserId(USER_ID);
    }

    @Test
    void revokeMarksAnExistingTokenAsRevoked() {
        RefreshToken token = new RefreshToken(RefreshTokenService.hash("raw"), USER_ID, NOW, NOW.plusSeconds(60));
        when(repository.findByTokenHash(RefreshTokenService.hash("raw"))).thenReturn(Optional.of(token));

        service.revoke("raw");

        assertThat(token.isRevoked()).isTrue();
        verify(repository).save(token);
    }

    @Test
    void revokeIgnoresUnknownTokens() {
        when(repository.findByTokenHash(RefreshTokenService.hash("unknown"))).thenReturn(Optional.empty());

        assertThatCode(() -> service.revoke("unknown")).doesNotThrowAnyException();
        verify(repository, never()).save(any());
    }
}
