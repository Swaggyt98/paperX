package com.paperx.user;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public class UserAccountRepository {
    private final JdbcTemplate jdbcTemplate;

    public UserAccountRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public Optional<UserAccount> findByUsername(String username) {
        List<UserAccount> users = jdbcTemplate.query(
                """
                        select id, username, password_hash, status, paid_enabled, whitelist_enabled
                        from users
                        where username = ?
                        """,
                (rs, rowNum) -> {
                    Long userId = rs.getLong("id");
                    return new UserAccount(
                            userId,
                            rs.getString("username"),
                            rs.getString("password_hash"),
                            rs.getString("status"),
                            rs.getBoolean("paid_enabled"),
                            rs.getBoolean("whitelist_enabled"),
                            findRoleCodes(userId)
                    );
                },
                username
        );
        return users.stream().findFirst();
    }

    private List<String> findRoleCodes(Long userId) {
        return jdbcTemplate.queryForList(
                """
                        select r.code
                        from roles r
                        join user_roles ur on ur.role_id = r.id
                        where ur.user_id = ?
                        order by r.code
                        """,
                String.class,
                userId
        );
    }
}
