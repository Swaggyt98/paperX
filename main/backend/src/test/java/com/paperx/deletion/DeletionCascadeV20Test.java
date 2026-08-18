package com.paperx.deletion;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Verifies the {@code ON DELETE CASCADE} contract on the V20 carrying tables
 * introduced by the Docling parser upgrade. The three artefact tables
 * ({@code paper_figures / paper_tables / paper_formulas}) all reference
 * {@code papers.id}, so deleting the paper must clear every dependent row
 * atomically without an explicit {@code DeletionService} branch.
 *
 * <p>Uses the local MySQL test container configured via {@code application-test.yml}
 * (same as every other Backend integration test).
 */
@SpringBootTest
@ActiveProfiles("test")
class DeletionCascadeV20Test {

    @Autowired
    private JdbcTemplate jdbc;

    private long paperId;

    @BeforeEach
    void setUp() {
        jdbc.update("delete from deletion_checks");
        jdbc.update("delete from deletion_jobs");
        jdbc.update("delete from retrieval_records");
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
        paperId = 4001L;
    }

    @Test
    void deletingPaperCascadesArtifacts() {
        jdbc.update(
                "insert into paper_figures (paper_id, figure_no, caption, page_no, bbox_json) "
                        + "values (?, ?, ?, ?, cast(? as json))",
                paperId, 1, "c", 1, "[0,0,1,1]");
        jdbc.update(
                "insert into paper_tables (paper_id, table_no, caption, page_no, bbox_json, rows_json) "
                        + "values (?, ?, ?, ?, cast(? as json), ?)",
                paperId, 1, "c", 1, "[0,0,1,1]", "[]");
        jdbc.update(
                "insert into paper_formulas (paper_id, formula_no, page_no, bbox_json, latex, display_mode) "
                        + "values (?, ?, ?, cast(? as json), ?, ?)",
                paperId, 1, 1, "[0,0,1,1]", "x^2", "display");

        Integer figsBefore = jdbc.queryForObject(
                "select count(*) from paper_figures where paper_id = ?", Integer.class, paperId);
        Integer tblsBefore = jdbc.queryForObject(
                "select count(*) from paper_tables where paper_id = ?", Integer.class, paperId);
        Integer fmlsBefore = jdbc.queryForObject(
                "select count(*) from paper_formulas where paper_id = ?", Integer.class, paperId);
        assertThat(figsBefore).isEqualTo(1);
        assertThat(tblsBefore).isEqualTo(1);
        assertThat(fmlsBefore).isEqualTo(1);

        jdbc.update("delete from papers where id = ?", paperId);

        Integer figsAfter = jdbc.queryForObject(
                "select count(*) from paper_figures where paper_id = ?", Integer.class, paperId);
        Integer tblsAfter = jdbc.queryForObject(
                "select count(*) from paper_tables where paper_id = ?", Integer.class, paperId);
        Integer fmlsAfter = jdbc.queryForObject(
                "select count(*) from paper_formulas where paper_id = ?", Integer.class, paperId);
        assertThat(figsAfter).isZero();
        assertThat(tblsAfter).isZero();
        assertThat(fmlsAfter).isZero();
    }

    @Test
    void deletingOnePaperKeepsArtefactsForAnother() {
        jdbc.update(
                """
                        insert into papers
                        (id, knowledge_base_id, owner_id, original_filename, object_key, content_type, file_size, status, created_at)
                        values (?, ?, ?, ?, ?, ?, ?, ?, current_timestamp)
                        """,
                4002L, 3001L, 1001L, "other.pdf",
                "knowledge-bases/3001/papers/test/p4002.pdf",
                "application/pdf", 100L, "PARSED");

        jdbc.update(
                "insert into paper_figures (paper_id, figure_no, caption, page_no, bbox_json) "
                        + "values (?, ?, ?, ?, cast(? as json))",
                paperId, 1, "first", 1, "[0,0,1,1]");
        jdbc.update(
                "insert into paper_figures (paper_id, figure_no, caption, page_no, bbox_json) "
                        + "values (?, ?, ?, ?, cast(? as json))",
                4002L, 1, "second", 1, "[0,0,1,1]");

        jdbc.update("delete from papers where id = ?", paperId);

        Integer figsKept = jdbc.queryForObject(
                "select count(*) from paper_figures where paper_id = ?", Integer.class, 4002L);
        Integer figsGone = jdbc.queryForObject(
                "select count(*) from paper_figures where paper_id = ?", Integer.class, paperId);
        assertThat(figsKept).isEqualTo(1);
        assertThat(figsGone).isZero();
    }
}
