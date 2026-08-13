package com.paperx.paper;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.sql.PreparedStatement;
import java.sql.Statement;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.Types;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

@Repository
public class PaperRepository {
    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;

    public PaperRepository(JdbcTemplate jdbcTemplate, ObjectMapper objectMapper) {
        this.jdbcTemplate = jdbcTemplate;
        this.objectMapper = objectMapper;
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
            long fileSize,
            String fileHash
    ) {
        KeyHolder keyHolder = new GeneratedKeyHolder();
        try {
            jdbcTemplate.update(connection -> {
                PreparedStatement statement = connection.prepareStatement(
                        """
                                insert into papers
                                (knowledge_base_id, owner_id, original_filename, object_key, content_type, file_size, file_hash, status, created_at)
                                values (?, ?, ?, ?, ?, ?, ?, 'PROCESSING', current_timestamp)
                                """,
                        Statement.RETURN_GENERATED_KEYS
                );
                statement.setLong(1, knowledgeBaseId);
                statement.setLong(2, ownerId);
                statement.setString(3, originalFilename);
                statement.setString(4, objectKey);
                statement.setString(5, contentType);
                statement.setLong(6, fileSize);
                statement.setString(7, fileHash);
                return statement;
            }, keyHolder);
        } catch (org.springframework.dao.DuplicateKeyException duplicate) {
            throw duplicate;
        }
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

    public List<PaperResponse> findByKnowledgeBaseId(Long knowledgeBaseId) {
        return jdbcTemplate.query(
                """
                        select id, knowledge_base_id, owner_id, original_filename, content_type, file_size, status, page_count, created_at
                        from papers
                        where knowledge_base_id = ?
                        order by id desc
                        """,
                (rs, rowNum) -> new PaperResponse(
                        rs.getLong("id"),
                        rs.getLong("knowledge_base_id"),
                        rs.getLong("owner_id"),
                        rs.getString("original_filename"),
                        rs.getString("content_type"),
                        rs.getLong("file_size"),
                        rs.getString("status"),
                        (Integer) rs.getObject("page_count"),
                        rs.getTimestamp("created_at").toInstant()
                ),
                knowledgeBaseId
        );
    }

    public Optional<PaperResponse> findById(Long paperId) {
        return jdbcTemplate.query(
                """
                        select id, knowledge_base_id, owner_id, original_filename, content_type, file_size, status, page_count, created_at
                        from papers
                        where id = ?
                        """,
                (rs, rowNum) -> new PaperResponse(
                        rs.getLong("id"),
                        rs.getLong("knowledge_base_id"),
                        rs.getLong("owner_id"),
                        rs.getString("original_filename"),
                        rs.getString("content_type"),
                        rs.getLong("file_size"),
                        rs.getString("status"),
                        (Integer) rs.getObject("page_count"),
                        rs.getTimestamp("created_at").toInstant()
                ),
                paperId
        ).stream().findFirst();
    }

    public List<PaperParagraphResponse> findParagraphsByPaperId(Long paperId) {
        return jdbcTemplate.query(
                """
                        select id, page_no, paragraph_index, text
                        from paper_paragraphs
                        where paper_id = ?
                        order by page_no, paragraph_index
                        """,
                (rs, rowNum) -> new PaperParagraphResponse(
                        rs.getLong("id"),
                        rs.getInt("page_no"),
                        rs.getInt("paragraph_index"),
                        rs.getString("text")
                ),
                paperId
        );
    }

    public Optional<PaperEmbeddingSourceResponse> findEmbeddingSourceByPaperId(Long paperId) {
        return jdbcTemplate.query(
                "select knowledge_base_id, embedding_status, embedding_version from papers where id = ?",
                (rs, rowNum) -> new PaperEmbeddingSourceResponse(
                        paperId,
                        rs.getLong("knowledge_base_id"),
                        rs.getString("embedding_status"),
                        rs.getString("embedding_version"),
                        findParagraphsByPaperId(paperId)
                ),
                paperId
        ).stream().findFirst();
    }

    public PaperEmbeddingMessage findEmbeddingMessageByTaskId(Long taskId, String embeddingVersion) {
        return jdbcTemplate.query(
                """
                        select p.id, p.knowledge_base_id
                        from paper_parse_tasks t
                        join papers p on p.id = t.paper_id
                        where t.id = ?
                        """,
                (rs, rowNum) -> new PaperEmbeddingMessage(
                        rs.getLong("id"),
                        rs.getLong("knowledge_base_id"),
                        embeddingVersion
                ),
                taskId
        ).stream().findFirst().orElseThrow(() -> new IllegalArgumentException("Parse task not found."));
    }

    public void updateEmbeddingStatus(
            Long paperId,
            PaperEmbeddingStatus status,
            String embeddingVersion,
            String errorCode,
            String errorMessage
    ) {
        int updated = jdbcTemplate.update(
                """
                        update papers
                        set embedding_status = ?,
                            embedding_version = ?,
                            embedding_error_code = ?,
                            embedding_error_message = ?,
                            indexed_at = case when ? = 'SUCCEEDED' then current_timestamp else null end
                        where id = ?
                        """,
                status.name(),
                embeddingVersion,
                status == PaperEmbeddingStatus.FAILED ? errorCode : null,
                status == PaperEmbeddingStatus.FAILED ? errorMessage : null,
                status.name(),
                paperId
        );
        if (updated == 0) {
            throw new IllegalArgumentException("Paper not found.");
        }
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void markEmbeddingPublishFailed(Long paperId) {
        updateEmbeddingStatus(
                paperId,
                PaperEmbeddingStatus.FAILED,
                null,
                "EMB_PUBLISH_FAILED",
                "Embedding message could not be published."
        );
    }

    @Transactional
    public int batchDelete(List<Long> paperIds, Long ownerId) {
        if (paperIds == null || paperIds.isEmpty()) {
            return 0;
        }
        // Verify ownership and count matching papers
        String placeholders = paperIds.stream().map(id -> "?").collect(Collectors.joining(","));
        List<Object> args = new ArrayList<>();
        args.add(ownerId);
        args.addAll(paperIds);
        Integer matchCount = jdbcTemplate.queryForObject(
                "select count(*) from papers where owner_id = ? and id in (" + placeholders + ")",
                Integer.class, args.toArray());
        if (matchCount == null || matchCount != paperIds.size()) {
            throw new IllegalArgumentException("One or more papers not found or not owned by user.");
        }
        // Delete parse tasks, paragraphs, then papers
        jdbcTemplate.update(
                "delete from paper_parse_tasks where paper_id in (" + placeholders + ")",
                paperIds.toArray());
        jdbcTemplate.update(
                "delete from paper_paragraphs where paper_id in (" + placeholders + ")",
                paperIds.toArray());
        jdbcTemplate.update(
                "delete from papers where id in (" + placeholders + ")",
                paperIds.toArray());
        return matchCount;
    }

    public boolean markParseSucceeded(
            Long taskId,
            Integer pageCount,
            Integer paragraphCount,
            List<PaperParseParagraphRequest> paragraphs
    ) {
        Long paperId = findPaperIdByTaskId(taskId);
        int updated = jdbcTemplate.update(
                "update paper_parse_tasks set status = 'SUCCEEDED', paragraph_count = ?, error_code = null, error_message = null, finished_at = current_timestamp where id = ? and status = 'PENDING'",
                paragraphCount,
                taskId
        );
        if (updated == 0) {
            requireTerminalParseTask(taskId);
            return false;
        }
        jdbcTemplate.update(
                """
                        update papers
                        set status = 'PARSED', page_count = ?, embedding_status = 'PENDING',
                            embedding_version = null, embedding_error_code = null,
                            embedding_error_message = null, indexed_at = null
                        where id = ?
                        """,
                pageCount,
                paperId
        );
        replaceParagraphs(paperId, paragraphs == null ? Collections.emptyList() : paragraphs);
        return true;
    }

    public void markParseFailed(Long taskId, String errorCode, String errorMessage) {
        Long paperId = findPaperIdByTaskId(taskId);
        int updated = jdbcTemplate.update(
                "update paper_parse_tasks set status = 'FAILED', error_code = ?, error_message = ?, finished_at = current_timestamp where id = ? and status = 'PENDING'",
                errorCode,
                errorMessage,
                taskId
        );
        if (updated == 0) {
            requireTerminalParseTask(taskId);
            return;
        }
        jdbcTemplate.update("update papers set status = 'FAILED' where id = ?", paperId);
    }
    
    public Optional<PaperResponse> findByKnowledgeBaseIdAndFileHash(Long knowledgeBaseId, String fileHash) {
        return jdbcTemplate.query(
                """
                        select id, knowledge_base_id, owner_id, original_filename, content_type, file_size, status, page_count, created_at
                        from papers
                        where knowledge_base_id = ? and file_hash = ?
                        """,
                (rs, rowNum) -> new PaperResponse(
                        rs.getLong("id"),
                        rs.getLong("knowledge_base_id"),
                        rs.getLong("owner_id"),
                        rs.getString("original_filename"),
                        rs.getString("content_type"),
                        rs.getLong("file_size"),
                        rs.getString("status"),
                        (Integer) rs.getObject("page_count"),
                        rs.getTimestamp("created_at").toInstant()
                ),
                knowledgeBaseId,
                fileHash
        ).stream().findFirst();
    }

    public Optional<Long> findLatestParseTaskIdByPaperId(Long paperId) {
        return jdbcTemplate.query(
                "select max(id) from paper_parse_tasks where paper_id = ?",
                (rs, rowNum) -> rs.getLong(1),
                paperId
        ).stream().filter(java.util.Objects::nonNull).findFirst();
    }

    public Optional<FileAccess> findFileAccessById(Long paperId) {
        return jdbcTemplate.query(
                """
                        select id, knowledge_base_id, owner_id, original_filename, object_key, content_type, file_size
                        from papers
                        where id = ?
                        """,
                this::mapFileAccess,
                paperId
        ).stream().findFirst();
    }

    public List<FileAccess> findFileAccessByIds(List<Long> paperIds) {
        if (paperIds.isEmpty()) {
            return List.of();
        }
        String placeholders = String.join(",", Collections.nCopies(paperIds.size(), "?"));
        return jdbcTemplate.query(
                "select id, knowledge_base_id, owner_id, original_filename, object_key, content_type, file_size " +
                        "from papers where id in (" + placeholders + ")",
                this::mapFileAccess,
                paperIds.toArray());
    }

    private FileAccess mapFileAccess(java.sql.ResultSet rs, int rowNum) throws java.sql.SQLException {
        return new FileAccess(
                rs.getLong("id"),
                rs.getLong("knowledge_base_id"),
                rs.getLong("owner_id"),
                rs.getString("original_filename"),
                rs.getString("object_key"),
                rs.getString("content_type"),
                rs.getLong("file_size")
        );
    }

    public record FileAccess(
            Long paperId,
            Long knowledgeBaseId,
            Long ownerId,
            String originalFilename,
            String objectKey,
            String contentType,
            Long fileSize
    ) {
    }


    private void requireTerminalParseTask(Long taskId) {
        String status = jdbcTemplate.queryForObject(
                "select status from paper_parse_tasks where id = ? for update",
                String.class,
                taskId
        );
        if ("SUCCEEDED".equals(status) || "FAILED".equals(status)) {
            return;
        }
        throw new IllegalStateException("Parse task has unsupported status " + status + ".");
    }

    public Long findPaperIdByTaskId(Long taskId) {
        return jdbcTemplate.query(
                "select paper_id from paper_parse_tasks where id = ?",
                (rs, rowNum) -> rs.getLong("paper_id"),
                taskId
        ).stream().findFirst().orElseThrow(() -> new IllegalArgumentException("Parse task not found."));
    }

    private void replaceParagraphs(Long paperId, List<PaperParseParagraphRequest> paragraphs) {
        paragraphs.forEach(paragraph -> PdfLocationValidator.validate(paragraph.location(), paragraph.pageNo()));
        jdbcTemplate.update("delete from paper_paragraphs where paper_id = ?", paperId);
        jdbcTemplate.batchUpdate(
                "insert into paper_paragraphs (paper_id, page_no, paragraph_index, text, location_json, created_at) values (?, ?, ?, ?, ?, current_timestamp)",
                paragraphs,
                100,
                (statement, paragraph) -> {
                    statement.setLong(1, paperId);
                    statement.setInt(2, paragraph.pageNo());
                    statement.setInt(3, paragraph.paragraphIndex());
                    statement.setString(4, paragraph.text());
                    if (paragraph.location() == null) {
                        statement.setNull(5, Types.OTHER);
                    } else {
                        try {
                            statement.setString(5, objectMapper.writeValueAsString(paragraph.location()));
                        } catch (com.fasterxml.jackson.core.JsonProcessingException ex) {
                            throw new IllegalStateException("Failed to serialize location for paragraph.", ex);
                        }
                    }
                }
        );
    }
}
