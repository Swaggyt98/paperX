package com.paperx.auth;

import java.time.Instant;
import java.util.List;

public record JwtClaims(
        String tokenId,
        Long userId,
        String username,
        List<String> roles,
        String type,
        Instant expiresAt
) {
}
