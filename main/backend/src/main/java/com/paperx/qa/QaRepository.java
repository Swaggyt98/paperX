package com.paperx.qa;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;

import java.sql.PreparedStatement;
import java.sql.Statement;
import java.util.List;
import java.util.Optional;

@Repository
public class QaRepository {
    private final JdbcTemplate jdbcTemplate;

    public QaRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public Optional<Long> findKnowledgeBaseOwnerId(Long knowledgeBaseId) {
        return jdbcTemplate.query(
                "select owner_id from knowledge_bases where id = ?",
                (rs, rowNum) -> rs.getLong("owner_id"),
                knowledgeBaseId
        ).stream().findFirst();
    }

    public Long createSession(Long knowledgeBaseId, Long userId, String title) {
        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbcTemplate.update(connection -> {
            PreparedStatement statement = connection.prepareStatement(
                    """
                            insert into qa_sessions
                            (knowledge_base_id, user_id, title, created_at, updated_at)
                            values (?, ?, ?, current_timestamp, current_timestamp)
                            """,
                    Statement.RETURN_GENERATED_KEYS
            );
            statement.setLong(1, knowledgeBaseId);
            statement.setLong(2, userId);
            statement.setString(3, title);
            return statement;
        }, keyHolder);
        Number key = keyHolder.getKey();
        if (key == null) {
            throw new IllegalStateException("QA session id was not generated.");
        }
        return key.longValue();
    }

    public List<QaSessionResponse> findSessions(Long knowledgeBaseId, Long userId) {
        return jdbcTemplate.query(
                """
                        select id, knowledge_base_id, title, created_at, updated_at
                        from qa_sessions
                        where knowledge_base_id = ? and user_id = ?
                        order by updated_at desc, id desc
                        """,
                (rs, rowNum) -> new QaSessionResponse(
                        rs.getLong("id"),
                        rs.getLong("knowledge_base_id"),
                        rs.getString("title"),
                        rs.getTimestamp("created_at").toInstant(),
                        rs.getTimestamp("updated_at").toInstant()
                ),
                knowledgeBaseId,
                userId
        );
    }

    public Optional<QaSessionAccess> findSessionAccess(Long sessionId) {
        return jdbcTemplate.query(
                """
                        select id, knowledge_base_id, user_id
                        from qa_sessions
                        where id = ?
                        """,
                (rs, rowNum) -> new QaSessionAccess(
                        rs.getLong("id"),
                        rs.getLong("knowledge_base_id"),
                        rs.getLong("user_id")
                ),
                sessionId
        ).stream().findFirst();
    }

    public Optional<QaSessionResponse> findSession(Long sessionId) {
        return jdbcTemplate.query(
                """
                        select id, knowledge_base_id, title, created_at, updated_at
                        from qa_sessions
                        where id = ?
                        """,
                (rs, rowNum) -> new QaSessionResponse(
                        rs.getLong("id"),
                        rs.getLong("knowledge_base_id"),
                        rs.getString("title"),
                        rs.getTimestamp("created_at").toInstant(),
                        rs.getTimestamp("updated_at").toInstant()
                ),
                sessionId
        ).stream().findFirst();
    }

    public List<QaMessageHistoryResponse> findMessages(Long sessionId) {
        return jdbcTemplate.query(
                """
                        select id, role, content, answer_mode, evidence_level, status,
                               error_code, uncertainty, created_at
                        from qa_messages
                        where session_id = ?
                        order by created_at, id
                        """,
                (rs, rowNum) -> new QaMessageHistoryResponse(
                        rs.getLong("id"),
                        rs.getString("role"),
                        rs.getString("content"),
                        rs.getString("answer_mode"),
                        rs.getString("evidence_level"),
                        rs.getString("status"),
                        rs.getString("error_code"),
                        rs.getString("uncertainty"),
                        rs.getTimestamp("created_at").toInstant(),
                        List.of()
                ),
                sessionId
        );
    }
}
