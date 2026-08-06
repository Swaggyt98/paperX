package com.paperx.admin;

import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;

@RestController
@RequestMapping("/api/v1/admin")
@PreAuthorize("hasRole('ROOT')")
public class AdminController {
    private final AdminService adminService;

    public AdminController(AdminService adminService) {
        this.adminService = adminService;
    }

    @GetMapping("/users")
    AdminUserListResponse listUsers(
            @RequestParam(required = false) String username,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return adminService.listUsers(username, status, page, size);
    }

    @PatchMapping("/users/{id}/roles")
    AdminUserSummary updateRoles(
            @PathVariable Long id,
            @Valid @RequestBody AdminUserRolesUpdateRequest request
    ) {
        return adminService.updateRoles(id, request == null ? null : request.roles());
    }

    @PatchMapping("/users/{id}/whitelist")
    AdminUserSummary updateWhitelist(
            @PathVariable Long id,
            @Valid @RequestBody AdminUserWhitelistUpdateRequest request
    ) {
        boolean enabled = request != null && request.enabled();
        String reason = request == null ? null : request.reason();
        return adminService.updateWhitelist(id, enabled, reason);
    }

    @GetMapping("/usage")
    AdminUsageResponse usage(
            @RequestParam("from") String from,
            @RequestParam("to") String to
    ) {
        return adminService.usage(parseDate(from, "from"), parseDate(to, "to"));
    }

    @GetMapping("/parse-failures")
    AdminParseFailureListResponse parseFailures(@RequestParam(defaultValue = "50") int limit) {
        return adminService.parseFailures(limit);
    }

    @PostMapping("/builtin-knowledge-bases")
    AdminBuiltinKnowledgeBaseResponse createBuiltinKnowledgeBase(
            @Valid @RequestBody AdminBuiltinKnowledgeBaseRequest request
    ) {
        List<String> tags = request == null ? null : request.tags();
        return adminService.createBuiltinKnowledgeBase(
                request == null ? null : request.name(),
                request == null ? null : request.researchArea(),
                request == null ? null : request.description(),
                tags,
                request == null ? null : request.domain()
        );
    }

    private static LocalDate parseDate(String value, String paramName) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(paramName + " is required.");
        }
        try {
            return LocalDate.parse(value);
        } catch (DateTimeParseException ex) {
            throw new IllegalArgumentException(paramName + " must be ISO date (YYYY-MM-DD).");
        }
    }
}
