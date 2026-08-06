package com.paperx.admin;

import java.util.List;

public record AdminUserRolesUpdateResponse(Long id, List<String> roles) {
}
