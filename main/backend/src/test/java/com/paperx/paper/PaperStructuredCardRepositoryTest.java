package com.paperx.paper;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
class PaperStructuredCardRepositoryTest {

    @Autowired JdbcTemplate jdbcTemplate;
    @Autowired PaperStructuredCardRepository repository;

    private static final long PAPER_ID = 4001L;

    @BeforeEach
    void setUp() {
        jdbcTemplate.update("delete from paper_structured_cards");
        jdbcTemplate.update("delete from paper_paragraphs");
        jdbcTemplate.update("delete from paper_parse_tasks");
        jdbcTemplate.update("delete from papers");
        jdbcTemplate.update("delete from knowledge_bases");
        jdbcTemplate.update("delete from user_roles");
        jdbcTemplate.update("delete from login_sessions");
        jdbcTemplate.update("delete from roles");
        jdbcTemplate.update("delete from users");

        jdbcTemplate.update(
                "insert into users (id, username, password_hash, status, paid_enabled, whitelist_enabled, created_at) values (?, ?, ?, ?, ?, ?, current_timestamp)",
                1001L, "alice", "hash", "ENABLED", true, true);
        jdbcTemplate.update(
                """
                        insert into knowledge_bases
                        (id, owner_id, name, research_area, description, tags_json, visibility, domain, created_at, updated_at)
                        values (?, ?, ?, ?, ?, ?, ?, ?, current_timestamp, current_timestamp)
                        """,
                3001L, 1001L, "kb", "ml", null, "[]", "PRIVATE", "ml");
                3001L, 1001L, "kb", "ml", "", "[]", "PRIVATE", "cs");
        jdbcTemplate.update(
                """
                        insert into papers
                        (id, knowledge_base_id, owner_id, original_filename, object_key, content_type, file_size, status, page_count, created_at, tags_json)
                        values (?, ?, ?, ?, ?, ?, ?, ?, ?, current_timestamp, ?)
                        """,
                PAPER_ID, 3001L, 1001L, "p.pdf", "k/p.pdf", "application/pdf", 100L, "PARSED", 1, "[]");
    }

    @Test
    void upsertPendingCreatesRowAndIsIdempotent() {
        repository.upsertPending(PAPER_ID);
        repository.upsertPending(PAPER_ID);
        assertThat(repository.countByPaperId(PAPER_ID)).isEqualTo(1);

        Optional<PaperStructuredCard> card = repository.findByPaperId(PAPER_ID);
        assertThat(card).isPresent();
        assertThat(card.get().status()).isEqualTo("PENDING");
        assertThat(card.get().errorCode()).isNull();
        assertThat(card.get().generatedAt()).isNull();
    }

    @Test
    void upsertSucceededOverwritesPendingAndStoresAllFields() {
        repository.upsertPending(PAPER_ID);
        var first = sampleFields("v1");
        repository.upsertSucceeded(PAPER_ID, first, java.time.Instant.parse("2026-08-06T10:00:00Z"));

        var card = repository.findByPaperId(PAPER_ID).orElseThrow();
        assertThat(card.status()).isEqualTo("SUCCEEDED");
        assertThat(card.method()).isEqualTo("v1.method");
        assertThat(card.researchProblem()).isEqualTo("v1.problem");
        assertThat(card.recommendedQuestions()).contains("v1.q1").contains("v1.q2");
        assertThat(card.generatedAt()).isEqualTo(java.time.Instant.parse("2026-08-06T10:00:00Z"));

        // Overwrite again, must remain a single row.
        var second = sampleFields("v2");
        repository.upsertSucceeded(PAPER_ID, second, java.time.Instant.parse("2026-08-06T11:00:00Z"));

        var overwritten = repository.findByPaperId(PAPER_ID).orElseThrow();
        assertThat(overwritten.method()).isEqualTo("v2.method");
        assertThat(overwritten.recommendedQuestions()).contains("v2.q1").contains("v2.q2");
        assertThat(repository.countByPaperId(PAPER_ID)).isEqualTo(1);
    }

    @Test
    void upsertFailedStoresErrorCodeAndMessage() {
        repository.upsertPending(PAPER_ID);
        repository.upsertFailed(PAPER_ID, "CARD_MODEL_FAILED", "model unavailable");

        var card = repository.findByPaperId(PAPER_ID).orElseThrow();
        assertThat(card.status()).isEqualTo("FAILED");
        assertThat(card.errorCode()).isEqualTo("CARD_MODEL_FAILED");
        assertThat(card.errorMessage()).isEqualTo("model unavailable");
    }

    @Test
    void findByPaperIdReturnsEmptyWhenAbsent() {
        assertThat(repository.findByPaperId(9999L)).isEmpty();
    }

    private static PaperStructuredCardInternalRequest.PaperStructuredCardFields sampleFields(String tag) {
        return new PaperStructuredCardInternalRequest.PaperStructuredCardFields(
                tag + ".problem",
                tag + ".method",
                tag + ".setup",
                tag + ".datasets",
                tag + ".baselines",
                tag + ".results",
                tag + ".conclusions",
                tag + ".limitations",
                List.of(tag + ".q1", tag + ".q2")
        );
    }
}
