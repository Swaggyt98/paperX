package com.paperx.knowledgebase;

/**
 * Aggregated counts for a single knowledge base, returned by
 * {@code GET /api/v1/knowledge-bases/{id}/stats}.
 *
 * <p>The fields intentionally avoid persisting a derived snapshot: every value
 * is computed on demand from {@code papers}, {@code paper_parse_tasks},
 * {@code qa_sessions}, {@code qa_messages} and {@code retrieval_records} so
 * that deleting a paper or rolling a parse task back automatically refreshes
 * the dashboard. Counters scoped to the last seven days follow the same
 * convention as the Admin usage endpoints.
 */
public record KnowledgeBaseStatsResponse(
        long papersTotal,
        long papersParsed,
        long papersParsing,
        long papersFailed,
        double parseSuccessRate,
        long qaSessionsTotal,
        long retrievalHits7d,
        double citationHitRate7d
) {
}