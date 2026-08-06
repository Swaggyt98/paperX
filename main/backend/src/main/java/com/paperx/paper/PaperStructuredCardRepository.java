package com.paperx.paper;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.sql.Types;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * Thin repository over the {@code paper_structured_cards} table.
 *
 * <p>One row per paper; the {@code uq_paper_structured_cards_paper} unique
 * index defined in V17 guarantees UPSERT semantics by paper id. All write
 * operations are idempotent: a second call simply overwrites the previous
 * row rather than appending.
 */
@Repository
public class PaperStructuredCardRepository {

    private static final RowMapper MAPPER = new RowMapper();

    private final JdbcTemplate jdbcTemplate;

    public PaperStructuredCardRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    /**
     * Insert a fresh PENDING row for the paper, replacing any existing row.
     * Called from {@code CardOrchestrationService} when a paper first
     * becomes eligible for card generation.
     */
    public void upsertPending(Long paperId) {
        jdbcTemplate.update(
                """
                        insert into paper_structured_cards
                            (paper_id, status, generated_at, updated_at)
                        values (?, 'PENDING', null, current_timestamp)
                        on duplicate key update
                            status = 'PENDING',
                            error_code = null,
                            error_message = null,
                            generated_at = null,
                            updated_at = current_timestamp
                        """,
                paperId
        );
    }

    /**
     * Mark the row SUCCEEDED and overwrite the nine content fields with
     * the values produced by the generator. {@code recommendedQuestions}
     * is stored as a newline-joined string so the column remains plain
     * TEXT (the front-end splits on newline for rendering).
     */
    public void upsertSucceeded(
            Long paperId,
            PaperStructuredCardInternalRequest.PaperStructuredCardFields fields,
            Instant generatedAt
    ) {
        if (fields == null) {
            throw new IllegalArgumentException("fields are required for SUCCEEDED status");
        }
        Timestamp generatedAtTs = generatedAt == null ? null : Timestamp.from(generatedAt);
        jdbcTemplate.update(
                """
                        insert into paper_structured_cards
                            (paper_id, research_problem, method, experiment_setup,
                             datasets, baselines, results, conclusions,
                             limitations, recommended_questions,
                             status, error_code, error_message, generated_at, updated_at)
                        values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 'SUCCEEDED', null, null, ?, current_timestamp)
                        on duplicate key update
                            research_problem = values(research_problem),
                            method = values(method),
                            experiment_setup = values(experiment_setup),
                            datasets = values(datasets),
                            baselines = values(baselines),
                            results = values(results),
                            conclusions = values(conclusions),
                            limitations = values(limitations),
                            recommended_questions = values(recommended_questions),
                            status = 'SUCCEEDED',
                            error_code = null,
                            error_message = null,
                            generated_at = values(generated_at),
                            updated_at = current_timestamp
                        """,
                paperId,
                fields.researchProblem(),
                fields.method(),
                fields.experimentSetup(),
                fields.datasets(),
                fields.baselines(),
                fields.results(),
                fields.conclusions(),
                fields.limitations(),
                joinQuestions(fields.recommendedQuestions()),
                generatedAtTs
        );
    }

    /**
     * Mark the row FAILED with the supplied error code and message. The
     * nine content fields are preserved so an operator can still see
     * partial output from the previous successful run.
     */
    public void upsertFailed(Long paperId, String errorCode, String errorMessage) {
        jdbcTemplate.update(
                """
                        insert into paper_structured_cards
                            (paper_id, status, error_code, error_message, updated_at)
                        values (?, 'FAILED', ?, ?, current_timestamp)
                        on duplicate key update
                            status = 'FAILED',
                            error_code = values(error_code),
                            error_message = values(error_message),
                            updated_at = current_timestamp
                        """,
                paperId,
                errorCode,
                errorMessage
        );
    }

    public Optional<PaperStructuredCard> findByPaperId(Long paperId) {
        List<PaperStructuredCard> rows = jdbcTemplate.query(
                """
                        select id, paper_id, research_problem, method, experiment_setup,
                               datasets, baselines, results, conclusions,
                               limitations, recommended_questions,
                               status, error_code, error_message, generated_at, updated_at
                        from paper_structured_cards
                        where paper_id = ?
                        """,
                MAPPER,
                paperId
        );
        return rows.stream().findFirst();
    }

    public long countByPaperId(Long paperId) {
        Long count = jdbcTemplate.queryForObject(
                "select count(*) from paper_structured_cards where paper_id = ?",
                Long.class,
                paperId
        );
        return count == null ? 0L : count;
    }

    private static String joinQuestions(List<String> questions) {
        if (questions == null || questions.isEmpty()) {
            return null;
        }
        return String.join("\n", questions);
    }

    private static final class RowMapper implements org.springframework.jdbc.core.RowMapper<PaperStructuredCard> {
        @Override
        public PaperStructuredCard mapRow(java.sql.ResultSet rs, int rowNum) throws java.sql.SQLException {
            return new PaperStructuredCard(
                    rs.getLong("id"),
                    rs.getLong("paper_id"),
                    rs.getString("research_problem"),
                    rs.getString("method"),
                    rs.getString("experiment_setup"),
                    rs.getString("datasets"),
                    rs.getString("baselines"),
                    rs.getString("results"),
                    rs.getString("conclusions"),
                    rs.getString("limitations"),
                    rs.getString("recommended_questions"),
                    rs.getString("status"),
                    rs.getString("error_code"),
                    rs.getString("error_message"),
                    toInstant(rs.getTimestamp("generated_at")),
                    toInstant(rs.getTimestamp("updated_at"))
            );
        }

        private static Instant toInstant(Timestamp ts) {
            return ts == null ? null : ts.toInstant();
        }
    }
}