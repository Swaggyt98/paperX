package com.paperx.graph;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
class GraphServiceTest {

    @Autowired GraphService service;
    @Autowired GraphRepository repository;
    @Autowired JdbcTemplate jdbcTemplate;

    @BeforeEach
    void setUp() {
        jdbcTemplate.update("delete from graph_edges");
        jdbcTemplate.update("delete from graph_nodes");
        jdbcTemplate.update("delete from qa_citations");
        jdbcTemplate.update("delete from qa_messages");
        jdbcTemplate.update("delete from qa_sessions");
        jdbcTemplate.update("delete from retrieval_records");
        jdbcTemplate.update("delete from paper_structured_cards");
        jdbcTemplate.update("delete from paper_paragraphs");
        jdbcTemplate.update("delete from paper_parse_tasks");
        jdbcTemplate.update("delete from papers");
        jdbcTemplate.update("delete from knowledge_bases");
        jdbcTemplate.update("delete from user_roles");
        jdbcTemplate.update("delete from login_sessions");
        jdbcTemplate.update("delete from roles");
        jdbcTemplate.update("delete from deletion_checks");
        jdbcTemplate.update("delete from deletion_jobs");
        jdbcTemplate.update("delete from users");

        jdbcTemplate.update(
                "insert into users (id, username, password_hash, status, paid_enabled, whitelist_enabled, created_at) values (?, ?, ?, ?, ?, ?, current_timestamp)",
                1001L, "demo", "hash", "ENABLED", true, true);
        jdbcTemplate.update(
                """
                        insert into knowledge_bases
                        (id, owner_id, name, research_area, description, tags_json, visibility, domain, created_at, updated_at)
                        values (?, ?, ?, ?, ?, ?, ?, ?, current_timestamp, current_timestamp)
                        """,
                3001L, 1001L, "LLM Papers", "NLP", "Owned by demo", "[\"llm\"]", "PRIVATE", "computer-science");
    }

    private void insertPaper(long paperId, String method, String datasets, String researchProblem) {
        jdbcTemplate.update(
                """
                        insert into papers
                        (id, knowledge_base_id, owner_id, original_filename, object_key, content_type, file_size, status, page_count, created_at, tags_json)
                        values (?, ?, ?, ?, ?, ?, ?, ?, ?, current_timestamp, ?)
                        """,
                paperId, 3001L, 1001L, "p" + paperId + ".pdf",
                "knowledge-bases/3001/papers/test/p" + paperId + ".pdf",
                "application/pdf", 100L, "PARSED", 1, "[]");
        jdbcTemplate.update(
                "insert into paper_structured_cards (paper_id, research_problem, method, results, status) values (?, ?, ?, ?, 'PENDING')",
                "insert into paper_structured_cards (paper_id, research_problem, method, results, status, updated_at) values (?, ?, ?, ?, 'PENDING', current_timestamp)",
                paperId, researchProblem, method, "OK");
        if (datasets != null) {
            jdbcTemplate.update(
                    "update paper_structured_cards set datasets = ? where paper_id = ?",
                    datasets, paperId);
        }
    }

    @Test
    void emptyKbReturnsEmptyGraph() {
        GraphResponse response = service.getOrGeneratePaperRelations(3001L, "demo");
        assertThat(response.nodes()).isEmpty();
        assertThat(response.edges()).isEmpty();
        assertThat(response.generated()).isTrue();
    }

    @Test
    void generatesSameMethodEdgesForMatchingMethods() {
        insertPaper(4001L, "Transformer", "CIFAR-10", "Image recognition");
        insertPaper(4002L, "Transformer", "ImageNet", "Visual classification");

        GraphResponse response = service.getOrGeneratePaperRelations(3001L, "demo");

        assertThat(response.generated()).isTrue();
        assertThat(response.nodes()).hasSize(2);
        assertThat(response.edges()).hasSize(1);
        assertThat(response.edges().get(0).edgeType()).isEqualTo("SAME_METHOD");
        assertThat(response.edges().get(0).weight()).isEqualTo(1.0);
    }

    @Test
    void generatesSharesDatasetEdgesForCommonDatasets() {
        insertPaper(4001L, "MethodA", "CIFAR-10, MNIST", "Problem1");
        insertPaper(4002L, "MethodB", "MNIST", "Problem2");
        insertPaper(4003L, "MethodC", "COCO", "Problem3");

        GraphResponse response = service.getOrGeneratePaperRelations(3001L, "demo");

        assertThat(response.nodes()).hasSize(3);
        // 4001 shares MNIST with 4002 only
        long sameMethodCount = response.edges().stream()
                .filter(e -> "SHARES_DATASET".equals(e.edgeType())).count();
        assertThat(sameMethodCount).isEqualTo(1);
    }

    @Test
    void returnsCachedGraphOnSecondCall() {
        insertPaper(4001L, "Transformer", null, "P1");
        insertPaper(4002L, "Transformer", null, "P2");

        service.getOrGeneratePaperRelations(3001L, "demo");
        GraphResponse response = service.getOrGeneratePaperRelations(3001L, "demo");

        assertThat(response.generated()).isFalse();
    }

    @Test
    void deletesAllNodesForRemovedPaperViaCascade() {
        insertPaper(4001L, "Transformer", null, "P1");
        insertPaper(4002L, "Transformer", null, "P2");
        service.getOrGeneratePaperRelations(3001L, "demo");
        assertThat(repository.countNodesByKbId(3001L)).isEqualTo(2);

        jdbcTemplate.update("delete from papers where id = 4001");

        assertThat(repository.findNodesByKbId(3001L)).hasSize(1);
        assertThat(repository.findNodesByKbId(3001L).get(0).paperId()).isEqualTo(4002L);
    }
}
