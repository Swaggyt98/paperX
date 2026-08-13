package com.paperx.citation;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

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
                               c.paragraph_id, c.page_no, c.quote_text, c.location_json
                        from qa_citations c
                        join qa_messages m on m.id = c.message_id
                        join qa_sessions s on s.id = m.session_id
                        join users u on u.id = s.user_id
                        join papers p on p.id = c.paper_id
                        join knowledge_bases kb on kb.id = p.knowledge_base_id and kb.id = s.knowledge_base_id
                        join paper_paragraphs pp on pp.id = c.paragraph_id and pp.paper_id = p.id
                        where c.id = ?
                        """,
                (rs, rowNum) -> new CitationAccess(
                        rs.getLong("id"), rs.getLong("user_id"), rs.getLong("knowledge_base_owner_id"),
                        rs.getLong("paper_owner_id"), rs.getLong("paper_id"),
                        rs.getString("original_filename"), rs.getLong("paragraph_id"),
                        rs.getInt("page_no"), rs.getString("quote_text"), rs.getString("location_json")),
                citationId
        ).stream().findFirst();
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
        String locationJson
) {
}
