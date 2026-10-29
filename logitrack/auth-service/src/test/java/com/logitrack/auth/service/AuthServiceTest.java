package com.logitrack.auth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.UUID;

import com.logitrack.auth.client.UserServiceClient;
import com.logitrack.auth.dto.LoginRequest;
import com.logitrack.auth.dto.TokenResponse;
import com.logitrack.auth.dto.UserInfo;
import com.logitrack.auth.exception.InvalidCredentialsException;
import com.logitrack.auth.exception.InvalidTokenException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    private static final UserInfo USER = new UserInfo(UUID.randomUUID(), "Ana Souza", "ana@logitrack.com", "CLIENTE");

    @Mock
    private UserServiceClient userServiceClient;

    @Mock
    private JwtService jwtService;

    @Mock
    private RefreshTokenService refreshTokenService;

    @InjectMocks
    private AuthService authService;

    @Test
    void loginIssuesAccessAndRefreshTokensForValidCredentials() {
        when(userServiceClient.authenticate("ana@logitrack.com", "secret123")).thenReturn(Optional.of(USER));
        when(jwtService.generateAccessToken(USER)).thenReturn(new JwtService.IssuedToken("access-jwt", 1800));
        when(refreshTokenService.issue(USER.id())).thenReturn("refresh-token");

        TokenResponse response = authService.login(new LoginRequest("ana@logitrack.com", "secret123"));

        assertThat(response.accessToken()).isEqualTo("access-jwt");
        assertThat(response.refreshToken()).isEqualTo("refresh-token");
        assertThat(response.tokenType()).isEqualTo("Bearer");
        assertThat(response.expiresIn()).isEqualTo(1800);
    }

    @Test
    void loginFailsWhenUserServiceRejectsCredentials() {
        when(userServiceClient.authenticate("ana@logitrack.com", "wrong")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> authService.login(new LoginRequest("ana@logitrack.com", "wrong")))
                .isInstanceOf(InvalidCredentialsException.class);

        verifyNoInteractions(jwtService, refreshTokenService);
    }

    @Test
    void refreshRotatesTokenAndReloadsTheUser() {
        when(refreshTokenService.consume("old-refresh")).thenReturn(USER.id());
        when(userServiceClient.findActiveById(USER.id())).thenReturn(Optional.of(USER));
        when(jwtService.generateAccessToken(USER)).thenReturn(new JwtService.IssuedToken("new-access", 1800));
        when(refreshTokenService.issue(USER.id())).thenReturn("new-refresh");

        TokenResponse response = authService.refresh("old-refresh");

        assertThat(response.accessToken()).isEqualTo("new-access");
        assertThat(response.refreshToken()).isEqualTo("new-refresh");
    }

    @Test
    void refreshFailsWhenTheUserIsNoLongerActive() {
        when(refreshTokenService.consume("old-refresh")).thenReturn(USER.id());
        when(userServiceClient.findActiveById(USER.id())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> authService.refresh("old-refresh"))
                .isInstanceOf(InvalidTokenException.class);

        verify(refreshTokenService, never()).issue(USER.id());
    }

    @Test
    void refreshPropagatesInvalidRefreshToken() {
        when(refreshTokenService.consume("bogus")).thenThrow(new InvalidTokenException("Invalid refresh token"));

        assertThatThrownBy(() -> authService.refresh("bogus")).isInstanceOf(InvalidTokenException.class);

        verifyNoInteractions(userServiceClient, jwtService);
    }

    @Test
    void logoutRevokesTheRefreshToken() {
        authService.logout("some-refresh");

        verify(refreshTokenService).revoke("some-refresh");
    }
}
