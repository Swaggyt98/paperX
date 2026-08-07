package com.paperx.knowledgebase;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.EnumMap;
import java.util.Map;

/**
 * Read-only repository that aggregates per-knowledge-base statistics.
 *
 * <p>The repository is intentionally stateless: every method executes the
 * underlying SQL on demand so the dashboard always reflects the current
 * state of the database. The seven-day window matches the Admin usage
 * endpoints to keep cross-surface numbers comparable.
 */
@Repository
public class KnowledgeBaseStatsRepository {
    private final JdbcTemplate jdbcTemplate;

    public KnowledgeBaseStatsRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public PaperBreakdown countPapersByStatus(Long knowledgeBaseId) {
        Map<PaperStatusBucket, Long> counts = new EnumMap<>(PaperStatusBucket.class);
        for (PaperStatusBucket bucket : PaperStatusBucket.values()) {
            counts.put(bucket, 0L);
        }
        jdbcTemplate.query(
                """
                        select status, count(*) as total
                        from papers
                        where knowledge_base_id = ?
                        group by status
                        """,
                rs -> {
                    String raw = rs.getString("status");
                    long total = rs.getLong("total");
                    PaperStatusBucket bucket = PaperStatusBucket.fromDatabaseValue(raw);
                    counts.merge(bucket, total, Long::sum);
                    counts.merge(PaperStatusBucket.TOTAL, total, Long::sum);
                },
                knowledgeBaseId
        );
        return new PaperBreakdown(
                counts.get(PaperStatusBucket.TOTAL),
                counts.get(PaperStatusBucket.PARSED),
                counts.get(PaperStatusBucket.PROCESSING),
                counts.get(PaperStatusBucket.FAILED)
        );
    }

    public long countQaSessions(Long knowledgeBaseId) {
        Long value = jdbcTemplate.queryForObject(
                "select count(*) from qa_sessions where knowledge_base_id = ?",
                Long.class,
                knowledgeBaseId
        );
        return value == null ? 0L : value;
    }

    public long countRetrievalHitsLast7Days(Long knowledgeBaseId) {
        Long value = jdbcTemplate.queryForObject(
                """
                        select count(*)
                        from retrieval_records rr
                        join qa_messages qm on qm.id = rr.message_id
                        join qa_sessions qs on qs.id = qm.session_id
                        where qs.knowledge_base_id = ?
                          and rr.created_at >= current_timestamp - interval 7 day
                        """,
                Long.class,
                knowledgeBaseId
        );
        return value == null ? 0L : value;
    }

    public CitationWindow countCitationWindowLast7Days(Long knowledgeBaseId) {
        return jdbcTemplate.query(
                """
                        select
                            sum(case when qc.citation_id is null then 0 else 1 end) as answered_with_citation,
                            sum(1) as answered_total
                        from qa_messages qm
                        join qa_sessions qs on qs.id = qm.session_id
                        left join (
                            select distinct message_id, min(id) as citation_id
                            from qa_citations
                            group by message_id
                        ) qc on qc.message_id = qm.id
                        where qs.knowledge_base_id = ?
                          and qm.role = 'ASSISTANT'
                          and qm.status = 'ANSWERED'
                          and qm.created_at >= current_timestamp - interval 7 day
                        """,
                rs -> {
                    if (!rs.next()) {
                        return new CitationWindow(0L, 0L);
                    }
                    long withCitation = readNullableLong(rs, "answered_with_citation");
                    long total = readNullableLong(rs, "answered_total");
                    return new CitationWindow(withCitation, total);
                },
                knowledgeBaseId
        );
    }

    private static long readNullableLong(java.sql.ResultSet rs, String column) { try { long value = rs.getLong(column); return rs.wasNull() ? 0L : value; } catch (java.sql.SQLException exception) { throw new IllegalStateException("Failed to read " + column + " from result set.", exception); } }

    /**
     * Status buckets the dashboard cares about. {@link #TOTAL} mirrors the
     * row count across all statuses (including any future values) so the
     * counts always add up without us having to enumerate every enum.
     */
    public enum PaperStatusBucket {
        TOTAL,
        PARSED,
        PROCESSING,
        FAILED;

        static PaperStatusBucket fromDatabaseValue(String value) {
            if (value == null) {
                return PROCESSING;
            }
            return switch (value) {
                case "PARSED" -> PARSED;
                case "FAILED" -> FAILED;
                default -> PROCESSING;
            };
        }
    }

    public record PaperBreakdown(
            long total,
            long parsed,
            long processing,
            long failed
    ) {
    }

    public record CitationWindow(
            long withCitation,
            long total
    ) {
    }
}