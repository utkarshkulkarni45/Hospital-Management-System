package com.utkarsh.hms.auth.dto;

/**
 * {@code refreshToken} is returned once, at issue time. Only its hash is stored,
 * so a database leak cannot be replayed as a token.
 */
public record AuthResponse(
        String accessToken,
        String tokenType,
        long expiresInSeconds,
        String refreshToken,
        UserResponse user) {

    public static AuthResponse bearer(String accessToken, long expiresInSeconds, String refreshToken,
                                      UserResponse user) {
        return new AuthResponse(accessToken, "Bearer", expiresInSeconds, refreshToken, user);
    }
}
