package com.paperx.paper;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;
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
    private final PaperParsedArtifactsRepository parsedArtifactsRepository;

    public PaperRepository(JdbcTemplate jdbcTemplate, ObjectMapper objectMapper,
                           PaperParsedArtifactsRepository parsedArtifactsRepository) {
        this.jdbcTemplate = jdbcTemplate;
        this.objectMapper = objectMapper;
        this.parsedArtifactsRepository = parsedArtifactsRepository;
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
        } catch (DuplicateKeyException duplicate) {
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

    public List<PaperResponse> findByKnowledgeBaseId(Long knowledgeBaseId, List<String> tagFilters) {
        StringBuilder sql = new StringBuilder("""
                select id, knowledge_base_id, owner_id, original_filename, content_type, file_size, status, page_count, created_at, tags_json
                from papers
                where knowledge_base_id = ?
                """);
        List<Object> args = new ArrayList<>();
        args.add(knowledgeBaseId);
        appendTagPredicates(sql, args, tagFilters);
        sql.append(" order by id desc");
        return jdbcTemplate.query(sql.toString(), (rs, rowNum) -> mapPaper(rs), args.toArray());
    }

    public Optional<PaperResponse> findById(Long paperId) {
        return jdbcTemplate.query(
                """
                        select id, knowledge_base_id, owner_id, original_filename, content_type, file_size, status, page_count, created_at, tags_json
                        from papers
                        where id = ?
                        """,
                (rs, rowNum) -> mapPaper(rs),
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
        jdbcTemplate.update(
                """
                        update papers
                        set embedding_status = ?,
                            embedding_version = ?,
                            embedding_error_code = ?,
                            embedding_error_message = ?,
                            indexed_at = case when ? = 'SUCCEEDED' then current_timestamp else indexed_at end
                        where id = ?
                        """,
                status.name(),
                embeddingVersion,
                errorCode,
                errorMessage,
                status.name(),
                paperId
        );
    }

    public List<String> findTagsByKnowledgeBaseId(Long knowledgeBaseId) {
        return jdbcTemplate.query(
                "select distinct json_unquote(json_extract(tags_json, concat('$[', idx, ']'))) as tag\n" +
                        "from papers\n" +
                        "join (select 0 as idx union all select 1 union all select 2 union all select 3 union all select 4\n" +
                        "      union all select 5 union all select 6 union all select 7 union all select 8 union all select 9) indexes\n" +
                        "where knowledge_base_id = ?\n" +
                        "  and json_unquote(json_extract(tags_json, concat('$[', idx, ']'))) is not null\n" +
                        "order by tag",
                (rs, rowNum) -> rs.getString("tag"),
                knowledgeBaseId
        );
    }

    @Transactional
    public boolean updateTags(Long paperId, List<String> tags) {
        String tagsJson = writeTagsJson(tags);
        int updated = jdbcTemplate.update(
                "update papers set tags_json = cast(? as json) where id = ?",
                tagsJson,
                paperId
        );
        return updated == 1;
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
        replaceParagraphs(paperId, paragraphs == null ? java.util.Collections.emptyList() : paragraphs);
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

    public void markEmbeddingPublishFailed(Long paperId) {
        updateEmbeddingStatus(
                paperId,
                PaperEmbeddingStatus.FAILED,
                null,
                "EMB_PUBLISH_FAILED",
                "Embedding message could not be published."
        );
    }

    public JdbcTemplate jdbcTemplateForInternalUse() {
        return jdbcTemplate;
    }

    public ObjectMapper objectMapperForInternalUse() {
        return objectMapper;
    }
    private static void appendTagPredicates(StringBuilder sql, List<Object> args, List<String> tagFilters) {
        if (tagFilters == null || tagFilters.isEmpty()) {
            return;
        }
        for (String tag : tagFilters) {
            if (tag == null || tag.isBlank()) {
                continue;
            }
            sql.append(" and json_contains(tags_json, json_quote(?))");
            args.add(tag);
        }
    }

    private PaperResponse mapPaper(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new PaperResponse(
                rs.getLong("id"),
                rs.getLong("knowledge_base_id"),
                rs.getLong("owner_id"),
                rs.getString("original_filename"),
                rs.getString("content_type"),
                rs.getLong("file_size"),
                rs.getString("status"),
                (Integer) rs.getObject("page_count"),
                rs.getTimestamp("created_at").toInstant(),
                readTags(rs.getString("tags_json"))
        );
    }

    private String writeTagsJson(List<String> tags) {
        if (tags == null) {
            throw new IllegalArgumentException("Tags payload must not be null");
        }
        try {
            return objectMapper.writeValueAsString(tags);
        } catch (Exception exception) {
            throw new IllegalStateException("Failed to serialize paper tags.", exception);
        }
    }

    private List<String> readTags(String tagsJson) {
        if (tagsJson == null || tagsJson.isBlank()) {
            return new ArrayList<>();
        }
        try {
            List<String> values = objectMapper.readValue(tagsJson, new TypeReference<>() {
            });
            return values == null ? new ArrayList<>() : values;
        } catch (Exception exception) {
            throw new IllegalStateException("Failed to deserialize paper tags.", exception);
        }
    }

    public Optional<PaperResponse> findByKnowledgeBaseIdAndFileHash(Long knowledgeBaseId, String fileHash) {
        return jdbcTemplate.query(
                """
                        select id, knowledge_base_id, owner_id, original_filename, content_type, file_size, status, page_count, created_at, tags_json
                        from papers
                        where knowledge_base_id = ? and file_hash = ?
                        """,
                (rs, rowNum) -> mapPaper(rs),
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
    @Transactional
    public void replaceParsedArtifacts(long paperId,
                                       PaperParseCallbackDtos.PaperParseResultDto dto) {
        parsedArtifactsRepository.replaceForPaper(paperId, dto);
    }


    public Optional<String> findFileEtag(Long paperId) {
        List<String> rows = jdbcTemplate.query(
                "select file_etag from papers where id = ?",
                (rs, rowNum) -> rs.getString("file_etag"),
                paperId
        );
        if (rows.isEmpty()) {
            return Optional.empty();
        }
        return Optional.ofNullable(rows.get(0));
    }

    public void updateFileEtag(Long paperId, String fileEtag) {
        if (fileEtag == null) {
            jdbcTemplate.update("update papers set file_etag = null where id = ?", paperId);
            return;
        }
        jdbcTemplate.update("update papers set file_etag = ? where id = ?", fileEtag, paperId);
    }

    /**
     * Idempotently mark a parse task as SUCCEEDED. Returns true when the task
     * was still PENDING and was flipped by this call; false when the task is
     * already in a terminal state (caller must then respect the prior outcome).
     */
    public boolean markParseTaskSucceeded(Long taskId) {
        int updated = jdbcTemplate.update(
                "update paper_parse_tasks set status = 'SUCCEEDED', error_code = null, error_message = null, finished_at = current_timestamp where id = ? and status = 'PENDING'",
                taskId);
        if (updated == 1) {
            return true;
        }
        requireTerminalParseTask(taskId);
        return false;
    }
}
