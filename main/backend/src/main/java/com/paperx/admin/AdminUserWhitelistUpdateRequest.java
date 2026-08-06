package com.paperx.admin;

public record AdminUserWhitelistUpdateRequest(
        boolean enabled,
        String reason
) {
}
