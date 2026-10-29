package com.logitrack.auth.service;

import java.util.UUID;

import com.logitrack.auth.client.UserServiceClient;
import com.logitrack.auth.dto.LoginRequest;
import com.logitrack.auth.dto.TokenResponse;
import com.logitrack.auth.dto.UserInfo;
import com.logitrack.auth.exception.InvalidCredentialsException;
import com.logitrack.auth.exception.InvalidTokenException;
import org.springframework.stereotype.Service;

@Service
public class AuthService {

    private final UserServiceClient userServiceClient;
    private final JwtService jwtService;
    private final RefreshTokenService refreshTokenService;

    public AuthService(UserServiceClient userServiceClient, JwtService jwtService,
                       RefreshTokenService refreshTokenService) {
        this.userServiceClient = userServiceClient;
        this.jwtService = jwtService;
        this.refreshTokenService = refreshTokenService;
    }

    public TokenResponse login(LoginRequest request) {
        UserInfo user = userServiceClient.authenticate(request.email(), request.password())
                .orElseThrow(InvalidCredentialsException::new);
        return issueTokens(user);
    }

    public TokenResponse refresh(String refreshToken) {
        UUID userId = refreshTokenService.consume(refreshToken);
        // The role is read again so role changes and deactivations apply as soon as the access token expires.
        UserInfo user = userServiceClient.findActiveById(userId)
                .orElseThrow(() -> new InvalidTokenException("User is no longer active"));
        return issueTokens(user);
    }

    public void logout(String refreshToken) {
        refreshTokenService.revoke(refreshToken);
    }

    private TokenResponse issueTokens(UserInfo user) {
        JwtService.IssuedToken accessToken = jwtService.generateAccessToken(user);
        String refreshToken = refreshTokenService.issue(user.id());
        return TokenResponse.bearer(accessToken.value(), refreshToken, accessToken.expiresInSeconds());
    }
}
