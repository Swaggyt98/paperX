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
 * Integration test for {@link PaperRepository#replaceParsedArtifacts}.
 *
 * <p>Uses the local MySQL test container configured via {@code application-test.yml}
 * (no Testcontainers dependency added; the same database powers every other
 * Backend integration test). V20 carrying tables and column additions come from
 * {@code V20__parsed_artifacts.sql}.
 */
@SpringBootTest
@ActiveProfiles("test")
class PaperRepositoryReplaceArtifactsTest {

    @Autowired
    private PaperRepository paperRepository;

    @Autowired
    private JdbcTemplate jdbc;

    private long paperId;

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
                "application/pdf", 100L, "PARSED");
        paperId = 4001L;
        jdbc.update(
                "insert into paper_paragraphs (paper_id, page_no, paragraph_index, text, created_at) values (?, ?, ?, ?, current_timestamp)",
                paperId, 1, 0, "Body text.");
    }

    @Test
    void replaceArtifactsIsIdempotent() {
        PaperParseCallbackDtos.ParsedFigureDto figure =
                new PaperParseCallbackDtos.ParsedFigureDto(1, "Fig 1", 1, List.of(0.0, 0.0, 100.0, 80.0));
        PaperParseCallbackDtos.ParsedTableDto table =
                new PaperParseCallbackDtos.ParsedTableDto(1, "Tbl 1", 1,
                        List.of(0.0, 0.0, 200.0, 80.0),
                        List.of(List.of("a"), List.of("b")));
        PaperParseCallbackDtos.ParsedFormulaDto formula =
                new PaperParseCallbackDtos.ParsedFormulaDto(1, 1, List.of(0.0, 0.0, 30.0, 12.0), "x^2", "display");
        PaperParseCallbackDtos.PaperParseResultDto dto =
                new PaperParseCallbackDtos.PaperParseResultDto(
                        1, 0, List.of(), List.of(), "OK",
                        List.of(table), List.of(formula), List.of(figure),
                        "DOCLING", List.of(), 0.9, 0.5, "etag1"
                );

        paperRepository.replaceParsedArtifacts(paperId, dto);
        paperRepository.replaceParsedArtifacts(paperId, dto);

        Integer figCount = jdbc.queryForObject(
                "select count(*) from paper_figures where paper_id = ?", Integer.class, paperId);
        Integer tblCount = jdbc.queryForObject(
                "select count(*) from paper_tables where paper_id = ?", Integer.class, paperId);
        Integer fmlCount = jdbc.queryForObject(
                "select count(*) from paper_formulas where paper_id = ?", Integer.class, paperId);
        assertThat(figCount).isEqualTo(1);
        assertThat(tblCount).isEqualTo(1);
        assertThat(fmlCount).isEqualTo(1);

        String figureCaption = jdbc.queryForObject(
                "select caption from paper_figures where paper_id = ?", String.class, paperId);
        assertThat(figureCaption).isEqualTo("Fig 1");
        String tableRows = jdbc.queryForObject(
                "select rows_json from paper_tables where paper_id = ?", String.class, paperId);
        assertThat(tableRows).contains("\"a\"").contains("\"b\"");
        String latex = jdbc.queryForObject(
                "select latex from paper_formulas where paper_id = ?", String.class, paperId);
        assertThat(latex).isEqualTo("x^2");
        String displayMode = jdbc.queryForObject(
                "select display_mode from paper_formulas where paper_id = ?", String.class, paperId);
        assertThat(displayMode).isEqualTo("display");

        String parsedBy = jdbc.queryForObject(
                "select parsed_by from paper_paragraphs where paper_id = ? limit 1", String.class, paperId);
        assertThat(parsedBy).isEqualTo("DOCLING");
    }

    @Test
    void missingArtifactsAreTolerated() {
        // When the callback arrives with no artefacts, the repository should
        // clear stale rows for the paper and still succeed without throwing.
        // paper_paragraphs.parsed_by is bumped to the parser (defaults to DOCLING
        // via the DTO's compact constructor), which is the correct behaviour.
        PaperParseCallbackDtos.PaperParseResultDto populated =
                new PaperParseCallbackDtos.PaperParseResultDto(
                        0, 0, List.of(), List.of(), "OK",
                        List.of(new PaperParseCallbackDtos.ParsedTableDto(7, "stub", 1,
                                List.of(0.0, 0.0, 10.0, 10.0), List.of(List.of("x")))),
                        null, null, "DOCLING", null, null, null, null);
        paperRepository.replaceParsedArtifacts(paperId, populated);

        Integer tblBefore = jdbc.queryForObject(
                "select count(*) from paper_tables where paper_id = ?", Integer.class, paperId);
        assertThat(tblBefore).isEqualTo(1);

        // Now wipe all artefacts via the empty payload.
        PaperParseCallbackDtos.PaperParseResultDto empty =
                new PaperParseCallbackDtos.PaperParseResultDto(
                        0, 0, List.of(), List.of(), "OK",
                        null, null, null, null, null, null, null, null);
        paperRepository.replaceParsedArtifacts(paperId, empty);

        Integer tblAfter = jdbc.queryForObject(
                "select count(*) from paper_tables where paper_id = ?", Integer.class, paperId);
        Integer figAfter = jdbc.queryForObject(
                "select count(*) from paper_figures where paper_id = ?", Integer.class, paperId);
        Integer fmlAfter = jdbc.queryForObject(
                "select count(*) from paper_formulas where paper_id = ?", Integer.class, paperId);
        assertThat(tblAfter).isZero();
        assertThat(figAfter).isZero();
        assertThat(fmlAfter).isZero();
    }
}
