package com.paperx.graph;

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
class GraphRepositoryTest {

    @Autowired JdbcTemplate jdbcTemplate;
    @Autowired GraphRepository repository;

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
        for (long pid : new long[]{4001L, 4002L}) {
            jdbcTemplate.update(
                    """
                            insert into papers
                            (id, knowledge_base_id, owner_id, original_filename, object_key, content_type, file_size, status, page_count, created_at, tags_json)
                            values (?, ?, ?, ?, ?, ?, ?, ?, ?, current_timestamp, ?)
                            """,
                    pid, 3001L, 1001L, "p.pdf",
                    "knowledge-bases/3001/papers/test/p" + pid + ".pdf",
                    "application/pdf", 100L, "PARSED", 1, "[]");
        }
    }

    @Test
    void createsAndReadsPaperNodes() {
        GraphNode nodeA = repository.createPaperNode(3001L, 4001L, "alice.pdf");
        GraphNode nodeB = repository.createPaperNode(3001L, 4002L, "bob.pdf");
        assertThat(nodeA.id()).isPositive();
        assertThat(nodeA.kbId()).isEqualTo(3001L);
        assertThat(nodeA.paperId()).isEqualTo(4001L);
        assertThat(nodeA.nodeType()).isEqualTo("PAPER");
        assertThat(nodeB.label()).isEqualTo("bob.pdf");

        List<GraphNode> nodes = repository.findNodesByKbId(3001L);
        assertThat(nodes).hasSize(2);

        Optional<GraphNode> found = repository.findNodeById(nodeA.id());
        assertThat(found).isPresent();
        assertThat(found.get().label()).isEqualTo("alice.pdf");
    }

    @Test
    void createsAndReadsEdges() {
        GraphNode nodeA = repository.createPaperNode(3001L, 4001L, "alice.pdf");
        GraphNode nodeB = repository.createPaperNode(3001L, 4002L, "bob.pdf");
        GraphEdge edge = repository.createEdge(nodeA.id(), nodeB.id(), "SAME_METHOD", 1.5);
        assertThat(edge.id()).isPositive();
        assertThat(edge.edgeType()).isEqualTo("SAME_METHOD");
        assertThat(edge.weight()).isEqualTo(1.5);

        List<GraphEdge> edges = repository.findEdgesByKbId(3001L);
        assertThat(edges).hasSize(1);
        assertThat(edges.get(0).sourceId()).isEqualTo(nodeA.id());
    }

    @Test
    void returnsThePaperAtTheOtherEndOfEachEdge() {
        jdbcTemplate.update(
                """
                        insert into papers
                        (id, knowledge_base_id, owner_id, original_filename, object_key, content_type, file_size, status, page_count, created_at)
                        values (?, ?, ?, ?, ?, ?, ?, ?, ?, current_timestamp)
                        """,
                4003L, 3001L, 1001L, "charlie.pdf",
                "knowledge-bases/3001/papers/test/p4003.pdf",
                "application/pdf", 100L, "PARSED", 1);

        GraphNode nodeA = repository.createPaperNode(3001L, 4001L, "alice.pdf");
        GraphNode nodeB = repository.createPaperNode(3001L, 4002L, "bob.pdf");
        GraphNode nodeC = repository.createPaperNode(3001L, 4003L, "charlie.pdf");
        repository.createEdge(nodeA.id(), nodeB.id(), "SHARES_DATASET", 1.0);
        repository.createEdge(nodeA.id(), nodeC.id(), "SHARES_DATASET", 1.0);

        assertThat(repository.findRelatedPapersForNode(nodeA.id()))
                .extracting(RelatedPaper::paperId)
                .containsExactly(4002L, 4003L);
    }

    @Test
    void returnsEmptyForKbWithoutGraph() {
        assertThat(repository.findNodesByKbId(9999L)).isEmpty();
        assertThat(repository.findEdgesByKbId(9999L)).isEmpty();
    }

    @Test
    void deleteByPaperIdCascades() {
        GraphNode nodeA = repository.createPaperNode(3001L, 4001L, "a.pdf");
        GraphNode nodeB = repository.createPaperNode(3001L, 4002L, "b.pdf");
        repository.createEdge(nodeA.id(), nodeB.id(), "SAME_METHOD", 1.0);
        int deleted = repository.deleteByPaperId(4001L);
        assertThat(deleted).isEqualTo(1);
        assertThat(repository.findNodesByKbId(3001L)).extracting(GraphNode::paperId).doesNotContain(4001L);
    }
}
