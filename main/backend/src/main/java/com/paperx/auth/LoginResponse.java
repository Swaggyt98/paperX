package com.paperx.auth;

public record LoginResponse(
        String accessToken,
        String refreshToken,
        UserProfileResponse userProfile
) {
}
