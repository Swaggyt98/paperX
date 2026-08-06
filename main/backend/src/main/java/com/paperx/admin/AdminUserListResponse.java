package com.paperx.admin;

import java.util.List;

public record AdminUserListResponse(List<AdminUserSummary> list, int total) {
}
