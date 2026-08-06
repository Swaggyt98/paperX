package com.paperx.user;

import java.util.List;

public record UserAccount(
        Long id,
        String username,
        String passwordHash,
        String status,
        boolean paidEnabled,
        boolean whitelistEnabled,
        List<String> roles
) {
    public boolean enabled() {
        return "ENABLED".equals(status);
    }
}
