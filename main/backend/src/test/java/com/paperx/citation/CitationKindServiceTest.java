package com.paperx.citation;

import com.paperx.paper.PaperParseCallbackDtos;
import com.paperx.paper.PaperService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Integration test for {@link CitationService#createCitation} across all four
 * citation kinds introduced by the V20 migration. The test seeds a paper with
 * one figure and exercises FIGURE citation persistence + target validation.
 */
@SpringBootTest
@ActiveProfiles("test")
class CitationKindServiceTest {

    @Autowired
    CitationService citationService;

    @Autowired
    PaperService paperService;

    @Autowired
    JdbcTemplate jdbc;

    private long paperId;

    @BeforeEach
    void setUp() {
        jdbc.update("delete from qa_citations");
        jdbc.update("delete from qa_messages");
        jdbc.update("delete from qa_sessions");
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
        jdbc.update(
                "insert into paper_parse_tasks (id, paper_id, status, created_at) values (?, ?, ?, current_timestamp)",
                5001L, 4001L, "PENDING");
        jdbc.update(
                "insert into paper_paragraphs (paper_id, page_no, paragraph_index, text, created_at) values (?, ?, ?, ?, current_timestamp)",
                4001L, 1, 0, "Body paragraph.");

        PaperParseCallbackDtos.ParsedFigureDto figure =
                new PaperParseCallbackDtos.ParsedFigureDto(1, "Fig 1", 1, List.of(0.0, 0.0, 100.0, 80.0));
        PaperParseCallbackDtos.ParsedTableDto table =
                new PaperParseCallbackDtos.ParsedTableDto(1, "Tbl 1", 1,
                        List.of(0.0, 0.0, 200.0, 80.0), List.of(List.of("a"), List.of("b")));
        PaperParseCallbackDtos.ParsedFormulaDto formula =
                new PaperParseCallbackDtos.ParsedFormulaDto(1, 1, List.of(0.0, 0.0, 30.0, 12.0), "x^2", "display");
        PaperParseCallbackDtos.PaperParseResultDto dto =
                new PaperParseCallbackDtos.PaperParseResultDto(
                        1, 0, List.of(), List.of(), "OK",
                        List.of(table), List.of(formula), List.of(figure),
                        "DOCLING", null, null, null, "etag");
        paperId = 4001L;
        paperService.handleParseSuccess(5001L, dto);
    }

    @Test
    void figureCitationPointsToFigureRow() {
        jdbc.update(
                "insert into qa_sessions (id, knowledge_base_id, user_id, title) values (?, ?, ?, ?)",
                6101L, 3001L, 1001L, "Session");
        jdbc.update(
                "insert into qa_messages (id, session_id, role, content, status) values (?, ?, ?, ?, ?)",
                6201L, 6101L, "ASSISTANT", "answer", "SUCCEEDED");

        CitationResponse cite = citationService.createCitation(
                paperId, 6201L,
                null,
                CitationKind.FIGURE,
                1,
                "Fig 1 caption",
                1,
                null,
                "snippet x");

        assertThat(cite.kind()).isEqualTo(CitationKind.FIGURE);
        assertThat(cite.targetNo()).isEqualTo(1);
        assertThat(cite.caption()).isEqualTo("Fig 1 caption");
        assertThat(cite.paragraphId()).isNull();

        String dbKind = jdbc.queryForObject(
                "select kind from qa_citations where id = ?", String.class, cite.citationId());
        Integer dbTargetNo = jdbc.queryForObject(
                "select target_no from qa_citations where id = ?", Integer.class, cite.citationId());
        String dbCaption = jdbc.queryForObject(
                "select caption from qa_citations where id = ?", String.class, cite.citationId());
        assertThat(dbKind).isEqualTo("FIGURE");
        assertThat(dbTargetNo).isEqualTo(1);
        assertThat(dbCaption).isEqualTo("Fig 1 caption");
    }

    @Test
    void unknownFigureNumberRaisesNotFound() {
        jdbc.update(
                "insert into qa_sessions (id, knowledge_base_id, user_id, title) values (?, ?, ?, ?)",
                6101L, 3001L, 1001L, "Session");
        jdbc.update(
                "insert into qa_messages (id, session_id, role, content, status) values (?, ?, ?, ?, ?)",
                6201L, 6101L, "ASSISTANT", "answer", "SUCCEEDED");

        assertThatThrownBy(() -> citationService.createCitation(
                paperId, 6201L,
                null,
                CitationKind.FIGURE,
                999,
                "missing",
                1,
                null,
                "snippet x"))
                .isInstanceOf(CitationNotFoundException.class);
    }
}
