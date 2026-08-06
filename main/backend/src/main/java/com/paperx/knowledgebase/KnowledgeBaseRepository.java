package com.paperx.knowledgebase;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;

import java.sql.PreparedStatement;
import java.sql.Statement;
import java.util.List;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class KnowledgeBaseRepository {
    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;

    public KnowledgeBaseRepository(JdbcTemplate jdbcTemplate, ObjectMapper objectMapper) {
        this.jdbcTemplate = jdbcTemplate;
        this.objectMapper = objectMapper;
    }

    public KnowledgeBaseResponse create(Long ownerId, CreateKnowledgeBaseRequest request) {
        KeyHolder keyHolder = new GeneratedKeyHolder();
        String tagsJson = writeTags(request.tags());
        jdbcTemplate.update(connection -> {
            PreparedStatement statement = connection.prepareStatement(
                    """
                            insert into knowledge_bases
                            (owner_id, name, research_area, description, tags_json, visibility, domain, created_at, updated_at)
                            values (?, ?, ?, ?, cast(? as json), ?, ?, current_timestamp, current_timestamp)
                            """,
                    Statement.RETURN_GENERATED_KEYS
            );
            statement.setLong(1, ownerId);
            statement.setString(2, request.name());
            statement.setString(3, request.researchArea());
            statement.setString(4, request.description());
            statement.setString(5, tagsJson);
            statement.setString(6, request.visibility());
            statement.setString(7, request.domain());
            return statement;
        }, keyHolder);

        Number id = keyHolder.getKey();
        return new KnowledgeBaseResponse(
                id == null ? null : id.longValue(),
                ownerId,
                request.name(),
                request.researchArea(),
                request.description(),
                request.tags(),
                request.visibility(),
                request.domain()
        );
    }

    public List<KnowledgeBaseResponse> findByOwnerId(Long ownerId) {
        return jdbcTemplate.query(
                """
                        select id, owner_id, name, research_area, description, tags_json, visibility, domain
                        from knowledge_bases
                        where owner_id = ? and is_builtin = false
                        order by id desc
                        """,
                (rs, rowNum) -> new KnowledgeBaseResponse(
                        rs.getLong("id"),
                        rs.getLong("owner_id"),
                        rs.getString("name"),
                        rs.getString("research_area"),
                        rs.getString("description"),
                        readTags(rs.getString("tags_json")),
                        rs.getString("visibility"),
                        rs.getString("domain")
                ),
                ownerId
        );
    }

    private String writeTags(List<String> tags) {
        try {
            return objectMapper.writeValueAsString(tags);
        } catch (Exception exception) {
            throw new IllegalStateException("Failed to serialize tags.", exception);
        }
    }

    private List<String> readTags(String tagsJson) {
        try {
            return objectMapper.readValue(tagsJson, new TypeReference<>() {
            });
        } catch (Exception exception) {
            throw new IllegalStateException("Failed to deserialize tags.", exception);
        }
    }

    @Transactional
    public boolean deleteByIdAndOwner(Long kbId, Long ownerId) {
        Integer count = jdbcTemplate.queryForObject(
                "select count(*) from knowledge_bases where id = ? and owner_id = ?",
                Integer.class, kbId, ownerId);
        if (count == null || count == 0) {
            return false;
        }

        jdbcTemplate.update("delete from qa_sessions where knowledge_base_id = ?", kbId);
        jdbcTemplate.update(
                "delete from paper_parse_tasks where paper_id in (select id from papers where knowledge_base_id = ?)",
                kbId);
        jdbcTemplate.update(
                "delete from paper_paragraphs where paper_id in (select id from papers where knowledge_base_id = ?)",
                kbId);
        jdbcTemplate.update("delete from papers where knowledge_base_id = ?", kbId);
        jdbcTemplate.update("delete from knowledge_bases where id = ? and owner_id = ?", kbId, ownerId);

        return true;
    }
}
