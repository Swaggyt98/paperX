package com.paperx.admin;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

@Repository
public class AdminRepository {
    private static final List<String> KNOWN_ROLES = List.of("USER", "ROOT");

    private final JdbcTemplate jdbcTemplate;

    public AdminRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public List<AdminUserSummary> findUsers(String usernameFilter, String statusFilter, int page, int size) {
        StringBuilder sql = new StringBuilder(
                "select id, username, password_hash, status, paid_enabled, whitelist_enabled, whitelist_reason, whitelisted_at, created_at from users where 1=1"
        );
        List<Object> args = new ArrayList<>();
        if (usernameFilter != null && !usernameFilter.isBlank()) {
            sql.append(" and username like ?");
            args.add("%" + usernameFilter + "%");
        }
        if (statusFilter != null && !statusFilter.isBlank()) {
            sql.append(" and status = ?");
            args.add(statusFilter);
        }
        sql.append(" order by id asc limit ? offset ?");
        int safeSize = Math.max(1, size);
        int safePage = Math.max(0, page);
        args.add(safeSize);
        args.add(safePage * safeSize);
        List<AdminUserSummary> rows = jdbcTemplate.query(
                sql.toString(),
                (rs, rowNum) -> new AdminUserSummary(
                        rs.getLong("id"),
                        rs.getString("username"),
                        rs.getString("status"),
                        rs.getBoolean("paid_enabled"),
                        rs.getBoolean("whitelist_enabled"),
                        rs.getString("whitelist_reason"),
                        toInstant(rs.getTimestamp("whitelisted_at")),
                        loadRoleCodes(rs.getLong("id")),
                        toInstant(rs.getTimestamp("created_at"))
                ),
                args.toArray()
        );
        return rows;
    }

    public int countUsers(String usernameFilter, String statusFilter) {
        StringBuilder sql = new StringBuilder("select count(*) from users where 1=1");
        List<Object> args = new ArrayList<>();
        if (usernameFilter != null && !usernameFilter.isBlank()) {
            sql.append(" and username like ?");
            args.add("%" + usernameFilter + "%");
        }
        if (statusFilter != null && !statusFilter.isBlank()) {
            sql.append(" and status = ?");
            args.add(statusFilter);
        }
        Integer count = jdbcTemplate.queryForObject(sql.toString(), Integer.class, args.toArray());
        return count == null ? 0 : count;
    }

    public Optional<Long> findUserId(Long id) {
        List<Long> rows = jdbcTemplate.query(
                "select id from users where id = ?",
                (rs, rowNum) -> rs.getLong("id"),
                id
        );
        return rows.stream().findFirst();
    }

    public List<String> findRoleCodes(Long userId) {
        return loadRoleCodes(userId);
    }

    public void replaceRoles(Long userId, List<String> roles) {
        jdbcTemplate.update("delete from user_roles where user_id = ?", userId);
        if (roles == null || roles.isEmpty()) {
            return;
        }
        for (String role : roles) {
            jdbcTemplate.update(
                    """
                            insert into user_roles (user_id, role_id)
                            select ?, id from roles where code = ?
                            """,
                    userId,
                    role
            );
        }
    }

    public void updateWhitelist(Long userId, boolean enabled, String reason) {
        if (enabled) {
            jdbcTemplate.update(
                    "update users set whitelist_enabled = true, whitelist_reason = ?, whitelisted_at = current_timestamp where id = ?",
                    reason,
                    userId
            );
        } else {
            jdbcTemplate.update(
                    "update users set whitelist_enabled = false, whitelist_reason = ?, whitelisted_at = null where id = ?",
                    reason,
                    userId
            );
        }
    }

    public AdminUserSummary findUserById(Long userId) {
        List<AdminUserSummary> rows = jdbcTemplate.query(
                """
                        select id, username, password_hash, status, paid_enabled, whitelist_enabled, whitelist_reason, whitelisted_at, created_at
                        from users where id = ?
                        """,
                (rs, rowNum) -> new AdminUserSummary(
                        rs.getLong("id"),
                        rs.getString("username"),
                        rs.getString("status"),
                        rs.getBoolean("paid_enabled"),
                        rs.getBoolean("whitelist_enabled"),
                        rs.getString("whitelist_reason"),
                        toInstant(rs.getTimestamp("whitelisted_at")),
                        loadRoleCodes(rs.getLong("id")),
                        toInstant(rs.getTimestamp("created_at"))
                ),
                userId
        );
        return rows.stream().findFirst().orElse(null);
    }

    public AdminUsageResponse aggregateUsage(LocalDate from, LocalDate to) {
        long uploadCount = countUploads(from, to);
        long parseCount = countParses(from, to);
        long qaCount = countQaMessages(from, to);
        return new AdminUsageResponse(from, to, uploadCount, parseCount, qaCount);
    }

    private long countUploads(LocalDate from, LocalDate to) {
        Instant start = from.atStartOfDay(ZoneOffset.UTC).toInstant();
        Instant end = to.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant();
        Long count = jdbcTemplate.queryForObject(
                "select count(*) from papers where created_at >= ? and created_at < ?",
                Long.class,
                Timestamp.from(start),
                Timestamp.from(end)
        );
        return count == null ? 0L : count;
    }

    private long countParses(LocalDate from, LocalDate to) {
        Instant start = from.atStartOfDay(ZoneOffset.UTC).toInstant();
        Instant end = to.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant();
        Long count = jdbcTemplate.queryForObject(
                "select count(*) from paper_parse_tasks where started_at >= ? and started_at < ?",
                Long.class,
                Timestamp.from(start),
                Timestamp.from(end)
        );
        return count == null ? 0L : count;
    }

    private long countQaMessages(LocalDate from, LocalDate to) {
        Instant start = from.atStartOfDay(ZoneOffset.UTC).toInstant();
        Instant end = to.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant();
        Long count = jdbcTemplate.queryForObject(
                "select count(*) from qa_messages where created_at >= ? and created_at < ?",
                Long.class,
                Timestamp.from(start),
                Timestamp.from(end)
        );
        return count == null ? 0L : count;
    }

    public List<AdminParseFailureResponse> findParseFailures(int limit) {
        int safeLimit = Math.max(1, Math.min(limit, 200));
        return jdbcTemplate.query(
                """
                        select p.id as paper_id, p.original_filename, p.knowledge_base_id, u.username as owner_username,
                               t.error_code, t.error_message, t.started_at, t.finished_at
                        from paper_parse_tasks t
                        join papers p on p.id = t.paper_id
                        join users u on u.id = p.owner_id
                        where t.status = 'FAILED'
                        order by t.finished_at desc, t.id desc
                        limit ?
                        """,
                (rs, rowNum) -> new AdminParseFailureResponse(
                        rs.getLong("paper_id"),
                        rs.getString("original_filename"),
                        rs.getLong("knowledge_base_id"),
                        rs.getString("owner_username"),
                        rs.getString("error_code"),
                        rs.getString("error_message"),
                        toInstant(rs.getTimestamp("started_at")),
                        toInstant(rs.getTimestamp("finished_at"))
                ),
                safeLimit
        );
    }

    public int countParseFailures() {
        Integer count = jdbcTemplate.queryForObject(
                "select count(*) from paper_parse_tasks where status = 'FAILED'",
                Integer.class
        );
        return count == null ? 0 : count;
    }

    public Long createBuiltinKnowledgeBase(
            String name,
            String researchArea,
            String description,
            List<String> tags,
            String domain,
            Long systemOwnerId
    ) {
        Map<String, Object> params = new HashMap<>();
        params.put("ownerId", systemOwnerId);
        params.put("name", name);
        params.put("researchArea", researchArea == null ? "" : researchArea);
        params.put("description", description == null ? "" : description);
        params.put("tagsJson", writeTagsJson(tags));
        params.put("domain", domain == null ? "" : domain);
        org.springframework.jdbc.support.KeyHolder keyHolder = new org.springframework.jdbc.support.GeneratedKeyHolder();
        jdbcTemplate.update(connection -> {
            java.sql.PreparedStatement statement = connection.prepareStatement(
                    """
                            insert into knowledge_bases
                            (owner_id, name, research_area, description, tags_json, visibility, domain, is_builtin, created_at, updated_at)
                            values (?, ?, ?, ?, ?, 'PUBLIC', ?, true, current_timestamp, current_timestamp)
                            """,
                    java.sql.Statement.RETURN_GENERATED_KEYS
            );
            statement.setLong(1, systemOwnerId);
            statement.setString(2, name);
            statement.setString(3, researchArea == null ? "" : researchArea);
            statement.setString(4, description == null ? "" : description);
            statement.setString(5, writeTagsJson(tags));
            statement.setString(6, domain == null ? "" : domain);
            return statement;
        }, keyHolder);
        Number key = keyHolder.getKey();
        if (key == null) {
            throw new IllegalStateException("Builtin knowledge base id was not generated.");
        }
        return key.longValue();
    }

    public Optional<Long> findSystemUserId() {
        List<Long> rows = jdbcTemplate.query(
                "select id from users where username = 'system' limit 1",
                (rs, rowNum) -> rs.getLong("id")
        );
        return rows.stream().findFirst();
    }

    public Optional<Long> createSystemUserIfMissing() {
        Optional<Long> existing = findSystemUserId();
        if (existing.isPresent()) {
            return existing;
        }
        org.springframework.jdbc.support.KeyHolder keyHolder = new org.springframework.jdbc.support.GeneratedKeyHolder();
        jdbcTemplate.update(connection -> {
            java.sql.PreparedStatement statement = connection.prepareStatement(
                    "insert into users (username, password_hash, status, paid_enabled, whitelist_enabled, created_at) values ('system', '{noop}disabled', 'ENABLED', false, false, current_timestamp)",
                    java.sql.Statement.RETURN_GENERATED_KEYS
            );
            return statement;
        }, keyHolder);
        Number key = keyHolder.getKey();
        if (key == null) {
            return Optional.empty();
        }
        return Optional.of(key.longValue());
    }

    private List<String> loadRoleCodes(Long userId) {
        return jdbcTemplate.query(
                """
                        select r.code
                        from roles r
                        join user_roles ur on ur.role_id = r.id
                        where ur.user_id = ?
                        order by r.code
                        """,
                (rs, rowNum) -> rs.getString("code"),
                userId
        );
    }

    public static List<String> normalizeRoles(List<String> requested) {
        if (requested == null) {
            return Collections.emptyList();
        }
        return requested.stream()
                .filter(role -> role != null && !role.isBlank())
                .map(String::toUpperCase)
                .filter(KNOWN_ROLES::contains)
                .distinct()
                .sorted()
                .collect(Collectors.toList());
    }

    public static List<String> normalizeTags(List<String> tags) {
        if (tags == null) {
            return Collections.emptyList();
        }
        return tags.stream()
                .filter(tag -> tag != null && !tag.isBlank())
                .map(String::trim)
                .distinct()
                .collect(Collectors.toList());
    }

    private String writeTagsJson(List<String> tags) {
        try {
            return new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsString(normalizeTags(tags));
        } catch (com.fasterxml.jackson.core.JsonProcessingException ex) {
            throw new IllegalStateException("Failed to serialize tags.", ex);
        }
    }

    private static Instant toInstant(Timestamp ts) {
        return ts == null ? null : ts.toInstant();
    }
}
