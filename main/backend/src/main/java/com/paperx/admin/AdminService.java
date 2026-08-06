package com.paperx.admin;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;

@Service
public class AdminService {
    private final AdminRepository adminRepository;

    public AdminService(AdminRepository adminRepository) {
        this.adminRepository = adminRepository;
    }

    @Transactional(readOnly = true)
    public AdminUserListResponse listUsers(String username, String status, int page, int size) {
        List<AdminUserSummary> rows = adminRepository.findUsers(username, status, page, size);
        int total = adminRepository.countUsers(username, status);
        return new AdminUserListResponse(rows, total);
    }

    @Transactional
    public AdminUserSummary updateRoles(Long userId, List<String> requestedRoles) {
        if (adminRepository.findUserId(userId).isEmpty()) {
            throw new AdminForbiddenException("User not found.");
        }
        List<String> normalized = AdminRepository.normalizeRoles(requestedRoles);
        if (requestedRoles != null && normalized.size() != requestedRoles.stream()
                .filter(r -> r != null && !r.isBlank())
                .map(String::toUpperCase)
                .distinct()
                .count()) {
            throw new AdminRoleInvalidException("Unknown role code supplied.");
        }
        adminRepository.replaceRoles(userId, normalized);
        return adminRepository.findUserById(userId);
    }

    @Transactional
    public AdminUserSummary updateWhitelist(Long userId, boolean enabled, String reason) {
        if (adminRepository.findUserId(userId).isEmpty()) {
            throw new AdminForbiddenException("User not found.");
        }
        String normalizedReason = (reason == null || reason.isBlank()) ? null : reason.trim();
        adminRepository.updateWhitelist(userId, enabled, normalizedReason);
        return adminRepository.findUserById(userId);
    }

    @Transactional(readOnly = true)
    public AdminUsageResponse usage(LocalDate from, LocalDate to) {
        if (from == null || to == null) {
            throw new IllegalArgumentException("from and to are required.");
        }
        if (to.isBefore(from)) {
            throw new IllegalArgumentException("to must be on or after from.");
        }
        return adminRepository.aggregateUsage(from, to);
    }

    @Transactional(readOnly = true)
    public AdminParseFailureListResponse parseFailures(int limit) {
        List<AdminParseFailureResponse> rows = adminRepository.findParseFailures(limit);
        return new AdminParseFailureListResponse(rows, rows.size());
    }

    @Transactional
    public AdminBuiltinKnowledgeBaseResponse createBuiltinKnowledgeBase(
            String name,
            String researchArea,
            String description,
            List<String> tags,
            String domain
    ) {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("name is required.");
        }
        Long systemUserId = adminRepository.findSystemUserId()
                .orElseGet(() -> adminRepository.createSystemUserIfMissing()
                        .orElseThrow(() -> new IllegalStateException("System user not available.")));
        List<String> normalizedTags = AdminRepository.normalizeTags(tags);
        Long id = adminRepository.createBuiltinKnowledgeBase(
                name.trim(),
                researchArea == null ? "" : researchArea.trim(),
                description == null ? "" : description.trim(),
                normalizedTags,
                domain == null ? "" : domain.trim(),
                systemUserId
        );
        return new AdminBuiltinKnowledgeBaseResponse(
                id,
                name.trim(),
                researchArea == null ? "" : researchArea.trim(),
                description == null ? "" : description.trim(),
                normalizedTags,
                domain == null ? "" : domain.trim(),
                true
        );
    }
}
