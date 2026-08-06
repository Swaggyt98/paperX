package com.paperx.admin;

import java.time.Instant;

public record AdminUserWhitelistUpdateResponse(
        Long id,
        boolean whitelistEnabled,
        String whitelistReason,
        Instant whitelistedAt
) {
}
