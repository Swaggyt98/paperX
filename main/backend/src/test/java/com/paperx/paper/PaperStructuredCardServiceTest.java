package com.paperx.paper;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@ActiveProfiles("test")
class PaperStructuredCardServiceTest {

    @Autowired JdbcTemplate jdbcTemplate;
    @Autowired PaperStructuredCardService service;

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
    void initPendingIsIdempotent() {
        service.initPending(PAPER_ID);
        service.initPending(PAPER_ID);
        var card = service.getByPaperId(PAPER_ID).orElseThrow();
        assertThat(card.status()).isEqualTo("PENDING");
    }

    @Test
    void succeededCallbackPersistsAllNineFields() {
        service.initPending(PAPER_ID);
        service.applyInternalCallback(PAPER_ID, new PaperStructuredCardInternalRequest(
                "SUCCEEDED",
                sampleFields(),
                null,
                null
        ));

        var card = service.getByPaperId(PAPER_ID).orElseThrow();
        assertThat(card.status()).isEqualTo("SUCCEEDED");
        assertThat(card.method()).isEqualTo("method");
        assertThat(card.researchProblem()).isEqualTo("problem");
        assertThat(card.recommendedQuestions()).contains("q1").contains("q2");
        assertThat(card.errorCode()).isNull();
        assertThat(card.generatedAt()).isNotNull();
    }

    @Test
    void failedCallbackRecordsErrorCodeAndMessage() {
        service.initPending(PAPER_ID);
        service.applyInternalCallback(PAPER_ID, new PaperStructuredCardInternalRequest(
                "FAILED",
                null,
                "CARD_MODEL_FAILED",
                "upstream timeout"
        ));

        var card = service.getByPaperId(PAPER_ID).orElseThrow();
        assertThat(card.status()).isEqualTo("FAILED");
        assertThat(card.errorCode()).isEqualTo("CARD_MODEL_FAILED");
        assertThat(card.errorMessage()).isEqualTo("upstream timeout");
    }

    @Test
    void succeededWithoutFieldsIsRejected() {
        assertThatThrownBy(() -> service.applyInternalCallback(PAPER_ID,
                new PaperStructuredCardInternalRequest("SUCCEEDED", null, null, null)))
                .isInstanceOf(PaperStructuredCardInvalidStatusException.class)
                .hasMessageContaining("fields are required");
    }

    @Test
    void succeededWithErrorFieldsIsRejected() {
        assertThatThrownBy(() -> service.applyInternalCallback(PAPER_ID,
                new PaperStructuredCardInternalRequest("SUCCEEDED", sampleFields(), "CARD_MODEL_FAILED", "oops")))
                .isInstanceOf(PaperStructuredCardInvalidStatusException.class)
                .hasMessageContaining("only allowed when status is FAILED");
    }

    @Test
    void failedWithUnknownErrorCodeIsRejected() {
        assertThatThrownBy(() -> service.applyInternalCallback(PAPER_ID,
                new PaperStructuredCardInternalRequest("FAILED", null, "CARD_OTHER", "boom")))
                .isInstanceOf(PaperStructuredCardInvalidStatusException.class)
                .hasMessageContaining("must be one of");
    }

    @Test
    void unknownStatusIsRejected() {
        assertThatThrownBy(() -> service.applyInternalCallback(PAPER_ID,
                new PaperStructuredCardInternalRequest("PARTIAL", null, null, null)))
                .isInstanceOf(PaperStructuredCardInvalidStatusException.class)
                .hasMessageContaining("SUCCEEDED or FAILED");
    }

    private static PaperStructuredCardInternalRequest.PaperStructuredCardFields sampleFields() {
        return new PaperStructuredCardInternalRequest.PaperStructuredCardFields(
                "problem",
                "method",
                "setup",
                "datasets",
                "baselines",
                "results",
                "conclusions",
                "limitations",
                List.of("q1", "q2")
        );
    }
}
