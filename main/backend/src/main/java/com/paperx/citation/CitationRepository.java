package com.paperx.citation;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;

import java.sql.PreparedStatement;
import java.sql.Statement;
import java.util.Optional;

@Repository
public class CitationRepository {
    private final JdbcTemplate jdbcTemplate;

    public CitationRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public Optional<CitationAccess> find(Long citationId) {
        return jdbcTemplate.query(
                """
                        select c.id, s.user_id, kb.owner_id as knowledge_base_owner_id,
                               p.owner_id as paper_owner_id, p.id as paper_id, p.original_filename,
                               c.paragraph_id, c.page_no, c.quote_text, c.location_json,
                               c.kind, c.target_no, c.caption
                        from qa_citations c
                        join qa_messages m on m.id = c.message_id
                        join qa_sessions s on s.id = m.session_id
                        join users u on u.id = s.user_id
                        join papers p on p.id = c.paper_id
                        join knowledge_bases kb on kb.id = p.knowledge_base_id and kb.id = s.knowledge_base_id
                        where c.id = ?
                        """,
                (rs, rowNum) -> new CitationAccess(
                        rs.getLong("id"), rs.getLong("user_id"), rs.getLong("knowledge_base_owner_id"),
                        rs.getLong("paper_owner_id"), rs.getLong("paper_id"),
                        rs.getString("original_filename"), rs.getObject("paragraph_id", Long.class),
                        rs.getInt("page_no"), rs.getString("quote_text"), rs.getString("location_json"),
                        CitationKind.parse(rs.getString("kind")),
                        rs.getObject("target_no", Integer.class),
                        rs.getString("caption")),
                citationId
        ).stream().findFirst();
    }

    /**
     * Insert a citation row. {@code kind} controls which columns are populated:
     * {@link CitationKind#PARAGRAPH} requires {@code paragraphId}, the other
     * kinds require {@code targetNo}.
     */
    public Long insert(CitationRow row) {
        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbcTemplate.update(connection -> {
            PreparedStatement statement = connection.prepareStatement(
                    """
                            insert into qa_citations
                            (message_id, paper_id, paragraph_id, page_no, quote_text,
                             location_json, support_claim, citation_label, kind, target_no, caption)
                            values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                            """,
                    Statement.RETURN_GENERATED_KEYS);
            statement.setLong(1, row.messageId());
            statement.setLong(2, row.paperId());
            if (row.paragraphId() == null) {
                statement.setNull(3, java.sql.Types.BIGINT);
            } else {
                statement.setLong(3, row.paragraphId());
            }
            statement.setInt(4, row.pageNo());
            statement.setString(5, row.quoteText());
            if (row.locationJson() == null) {
                statement.setNull(6, java.sql.Types.OTHER);
            } else {
                statement.setString(6, row.locationJson());
            }
            statement.setString(7, row.supportClaim());
            statement.setString(8, row.citationLabel());
            statement.setString(9, row.kind().name());
            if (row.targetNo() == null) {
                statement.setNull(10, java.sql.Types.INTEGER);
            } else {
                statement.setInt(10, row.targetNo());
            }
            statement.setString(11, row.caption());
            return statement;
        }, keyHolder);
        Number key = keyHolder.getKey();
        if (key == null) {
            throw new IllegalStateException("Citation id was not generated.");
        }
        return key.longValue();
    }

    public int countTargetsForKind(long paperId, CitationKind kind, int targetNo) {
        String sql = switch (kind) {
            case TABLE -> "select count(*) from paper_tables where paper_id = ? and table_no = ?";
            case FIGURE -> "select count(*) from paper_figures where paper_id = ? and figure_no = ?";
            case FORMULA -> "select count(*) from paper_formulas where paper_id = ? and formula_no = ?";
            case PARAGRAPH -> throw new IllegalStateException("PARAGRAPH citations validate paragraph_id, not (paper_id, target_no).");
        };
        Integer count = jdbcTemplate.queryForObject(sql, Integer.class, paperId, targetNo);
        return count == null ? 0 : count;
    }

    public record CitationRow(
            Long messageId,
            Long paperId,
            Long paragraphId,
            int pageNo,
            String quoteText,
            String locationJson,
            String supportClaim,
            String citationLabel,
            CitationKind kind,
            Integer targetNo,
            String caption
    ) {
    }
}

record CitationAccess(
        Long citationId,
        Long userId,
        Long knowledgeBaseOwnerId,
        Long paperOwnerId,
        Long paperId,
        String paperTitle,
        Long paragraphId,
        Integer pageNo,
        String quoteText,
        String locationJson,
        CitationKind kind,
        Integer targetNo,
        String caption
) {
}
