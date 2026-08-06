package com.paperx.admin;

import java.time.LocalDate;

public record AdminUsageResponse(
        LocalDate from,
        LocalDate to,
        long uploadCount,
        long parseCount,
        long qaCount
) {
}
