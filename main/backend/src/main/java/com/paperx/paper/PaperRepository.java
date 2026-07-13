package com.paperx.paper;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;

import java.sql.PreparedStatement;
import java.sql.Statement;
import java.util.Optional;

@Repository
public class PaperRepository {
    private final JdbcTemplate jdbcTemplate;

    public PaperRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public Optional<Long> findKnowledgeBaseOwnerId(Long knowledgeBaseId) {
        return jdbcTemplate.query(
                "select owner_id from knowledge_bases where id = ?",
                (rs, rowNum) -> rs.getLong("owner_id"),
                knowledgeBaseId
        ).stream().findFirst();
    }

    public Long createPaper(
            Long knowledgeBaseId,
            Long ownerId,
            String originalFilename,
            String objectKey,
            String contentType,
            long fileSize
    ) {
        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbcTemplate.update(connection -> {
            PreparedStatement statement = connection.prepareStatement(
                    """
                            insert into papers
                            (knowledge_base_id, owner_id, original_filename, object_key, content_type, file_size, status, created_at)
                            values (?, ?, ?, ?, ?, ?, 'PROCESSING', current_timestamp)
                            """,
                    Statement.RETURN_GENERATED_KEYS
            );
            statement.setLong(1, knowledgeBaseId);
            statement.setLong(2, ownerId);
            statement.setString(3, originalFilename);
            statement.setString(4, objectKey);
            statement.setString(5, contentType);
            statement.setLong(6, fileSize);
            return statement;
        }, keyHolder);
        Number key = keyHolder.getKey();
        if (key == null) {
            throw new IllegalStateException("Paper id was not generated.");
        }
        return key.longValue();
    }

    public Long createParseTask(Long paperId) {
        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbcTemplate.update(connection -> {
            PreparedStatement statement = connection.prepareStatement(
                    "insert into paper_parse_tasks (paper_id, status, created_at) values (?, 'PENDING', current_timestamp)",
                    Statement.RETURN_GENERATED_KEYS
            );
            statement.setLong(1, paperId);
            return statement;
        }, keyHolder);
        Number key = keyHolder.getKey();
        if (key == null) {
            throw new IllegalStateException("Parse task id was not generated.");
        }
        return key.longValue();
    }

    public void markParseSucceeded(Long taskId) {
        Long paperId = findPaperIdByTaskId(taskId);
        jdbcTemplate.update(
                "update paper_parse_tasks set status = 'SUCCEEDED', error_code = null, error_message = null, finished_at = current_timestamp where id = ?",
                taskId
        );
        jdbcTemplate.update("update papers set status = 'PARSED' where id = ?", paperId);
    }

    public void markParseFailed(Long taskId, String errorCode, String errorMessage) {
        Long paperId = findPaperIdByTaskId(taskId);
        jdbcTemplate.update(
                "update paper_parse_tasks set status = 'FAILED', error_code = ?, error_message = ?, finished_at = current_timestamp where id = ?",
                errorCode,
                errorMessage,
                taskId
        );
        jdbcTemplate.update("update papers set status = 'FAILED' where id = ?", paperId);
    }

    private Long findPaperIdByTaskId(Long taskId) {
        return jdbcTemplate.query(
                "select paper_id from paper_parse_tasks where id = ?",
                (rs, rowNum) -> rs.getLong("paper_id"),
                taskId
        ).stream().findFirst().orElseThrow(() -> new IllegalArgumentException("Parse task not found."));
    }
}
