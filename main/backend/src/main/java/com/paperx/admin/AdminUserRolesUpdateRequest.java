package com.paperx.admin;

import java.util.List;

public record AdminUserRolesUpdateRequest(List<String> roles) {
}
