package com.paperx.paper;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Integration test for {@link PaperService#handleParseSuccess}.
 *
 * <p>Uses the local MySQL test container configured via {@code application-test.yml}
 * (same as every other Backend integration test). V20 carrying tables and column
 * additions come from {@code V20__parsed_artifacts.sql}.
 */
@SpringBootTest
@ActiveProfiles("test")
class PaperServiceParseCallbackTest {

    @Autowired
    private PaperService paperService;

    @Autowired
    private JdbcTemplate jdbc;

    private long paperId;
    private long taskId;

    @BeforeEach
    void setUp() {
        jdbc.update("delete from paper_figures");
        jdbc.update("delete from paper_tables");
        jdbc.update("delete from paper_formulas");
        jdbc.update("delete from paper_paragraphs");
        jdbc.update("delete from paper_structured_cards");
        jdbc.update("delete from paper_parse_tasks");
        jdbc.update("delete from graph_edges");
        jdbc.update("delete from graph_nodes");
        jdbc.update("delete from papers");
        jdbc.update("delete from knowledge_bases");
        jdbc.update("delete from user_roles");
        jdbc.update("delete from login_sessions");
        jdbc.update("delete from users");

        jdbc.update(
                "insert into users (id, username, password_hash, status, paid_enabled, whitelist_enabled, created_at) values (?, ?, ?, ?, ?, ?, current_timestamp)",
                1001L, "demo", "hash", "ENABLED", true, true);
        jdbc.update(
                """
                        insert into knowledge_bases
                        (id, owner_id, name, research_area, description, tags_json, visibility, domain, created_at, updated_at)
                        values (?, ?, ?, ?, ?, ?, ?, ?, current_timestamp, current_timestamp)
                        """,
                3001L, 1001L, "LLM Papers", "NLP", "Owned by demo", "[\"llm\"]", "PRIVATE", "computer-science");
        jdbc.update(
                """
                        insert into papers
                        (id, knowledge_base_id, owner_id, original_filename, object_key, content_type, file_size, status, created_at)
                        values (?, ?, ?, ?, ?, ?, ?, ?, current_timestamp)
                        """,
                4001L, 3001L, 1001L, "p.pdf",
                "knowledge-bases/3001/papers/test/p4001.pdf",
                "application/pdf", 100L, "PROCESSING");
        jdbc.update(
                "insert into paper_parse_tasks (id, paper_id, status, created_at) values (?, ?, ?, current_timestamp)",
                5001L, 4001L, "PENDING");
        paperId = 4001L;
        taskId = 5001L;
        jdbc.update(
                "insert into paper_paragraphs (paper_id, page_no, paragraph_index, text, created_at) values (?, ?, ?, ?, current_timestamp)",
                paperId, 1, 0, "Body text.");
    }

    @Test
    void callbackWritesArtifactsAndEtag() {
        PaperParseCallbackDtos.ParsedFigureDto figure =
                new PaperParseCallbackDtos.ParsedFigureDto(1, "Fig 1", 1, List.of(0.0, 0.0, 50.0, 50.0));
        PaperParseCallbackDtos.PaperParseResultDto dto =
                new PaperParseCallbackDtos.PaperParseResultDto(
                        1, 0, List.of(), List.of(), "OK",
                        null, null, List.of(figure), "DOCLING", null, null, null, "etag-final");

        paperService.handleParseSuccess(taskId, dto);

        String fileEtag = jdbc.queryForObject(
                "select file_etag from papers where id = ?", String.class, paperId);
        assertThat(fileEtag).isEqualTo("etag-final");

        Integer c = jdbc.queryForObject(
                "select count(*) from paper_figures where paper_id = ?", Integer.class, paperId);
        assertThat(c).isEqualTo(1);

        String taskStatus = jdbc.queryForObject(
                "select status from paper_parse_tasks where id = ?", String.class, taskId);
        assertThat(taskStatus).isEqualTo("SUCCEEDED");
    }

    @Test
    void idempotentEtagSkipsArtifactRewrite() {
        PaperParseCallbackDtos.ParsedFigureDto figure =
                new PaperParseCallbackDtos.ParsedFigureDto(1, "Fig 1", 1, List.of(0.0, 0.0, 50.0, 50.0));
        PaperParseCallbackDtos.PaperParseResultDto first =
                new PaperParseCallbackDtos.PaperParseResultDto(
                        1, 0, List.of(), List.of(), "OK",
                        null, null, List.of(figure), "DOCLING", null, null, null, "etag-final");
        paperService.handleParseSuccess(taskId, first);
        Integer figsBefore = jdbc.queryForObject(
                "select count(*) from paper_figures where paper_id = ?", Integer.class, paperId);
        assertThat(figsBefore).isEqualTo(1);

        // Reset task to PENDING (simulates worker retry after the response was lost).
        jdbc.update("update paper_parse_tasks set status = 'PENDING', finished_at = null where id = ?", taskId);
        // Delete the figure so we can prove the second callback short-circuited.
        jdbc.update("delete from paper_figures where paper_id = ?", paperId);

        // Same etag -> idempotent skip.
        paperService.handleParseSuccess(taskId, first);
        Integer figsAfter = jdbc.queryForObject(
                "select count(*) from paper_figures where paper_id = ?", Integer.class, paperId);
        assertThat(figsAfter).isZero();

        String fileEtag = jdbc.queryForObject(
                "select file_etag from papers where id = ?", String.class, paperId);
        assertThat(fileEtag).isEqualTo("etag-final");

        String taskStatus = jdbc.queryForObject(
                "select status from paper_parse_tasks where id = ?", String.class, taskId);
        assertThat(taskStatus).isEqualTo("SUCCEEDED");
    }
}
