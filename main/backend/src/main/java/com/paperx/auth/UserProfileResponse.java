package com.paperx.auth;

import java.util.List;

public record UserProfileResponse(
        Long id,
        String username,
        List<String> roles,
        boolean paidEnabled,
        boolean whitelistEnabled
) {
}
