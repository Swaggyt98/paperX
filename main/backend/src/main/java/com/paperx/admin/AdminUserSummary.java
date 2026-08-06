package com.paperx.admin;

import java.time.Instant;
import java.util.List;

public record AdminUserSummary(
        Long id,
        String username,
        String status,
        boolean paidEnabled,
        boolean whitelistEnabled,
        String whitelistReason,
        Instant whitelistedAt,
        List<String> roles,
        Instant createdAt
) {
}
