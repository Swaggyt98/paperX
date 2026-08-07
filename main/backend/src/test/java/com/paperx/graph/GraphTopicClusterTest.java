package com.paperx.graph;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.util.List;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
class GraphTopicClusterTest {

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
                "insert into knowledge_bases (id, owner_id, name, research_area, description, tags_json, visibility, domain, created_at, updated_at) values (?, ?, ?, ?, ?, ?, ?, ?, current_timestamp, current_timestamp)",
                3001L, 1001L, "Topic Cluster KB", "NLP", null, "[]", "PRIVATE", "computer-science");
    }

    private void insertPaper(long paperId, String method, String datasets, String researchProblem) {
        jdbcTemplate.update(
                "insert into papers (id, knowledge_base_id, owner_id, original_filename, object_key, content_type, file_size, status, page_count, created_at) values (?, ?, ?, ?, ?, ?, ?, ?, ?, current_timestamp)",
                paperId, 3001L, 1001L, "p" + paperId + ".pdf",
                "knowledge-bases/3001/papers/test/p" + paperId + ".pdf",
                "application/pdf", 100L, "PARSED", 1);
        jdbcTemplate.update(
                "insert into paper_structured_cards (paper_id, research_problem, method, datasets, status, generated_at, updated_at) values (?, ?, ?, ?, ?, current_timestamp, current_timestamp)",
                paperId, researchProblem, method, datasets, "SUCCEEDED");
    }

    @Test
    void emptyKbReturnsEmptyTopicGraph() {
        GraphResponse response = service.getOrGenerateTopicClusters(3001L, "demo");
        assertThat(response.nodes()).isEmpty();
        assertThat(response.edges()).isEmpty();
        assertThat(response.generated()).isTrue();
    }

    @Test
    void singlePaperKbReturnsEmptyTopicGraph() {
        insertPaper(4001L, "transformer attention", "cifar imagenet", "image classification benchmark");
        GraphResponse response = service.getOrGenerateTopicClusters(3001L, "demo");
        assertThat(response.nodes()).isEmpty();
        assertThat(response.edges()).isEmpty();
        assertThat(response.generated()).isTrue();
    }

    @Test
    void similarPapersFormOneTopicCluster() {
        insertPaper(4001L, "transformer attention mechanism", "cifar imagenet benchmark", "image classification benchmark");
        insertPaper(4002L, "transformer attention mechanism", "cifar imagenet evaluation", "image classification evaluation");

        GraphResponse response = service.getOrGenerateTopicClusters(3001L, "demo");
        assertThat(response.generated()).isTrue();

        List<GraphNode> topicNodes = response.nodes().stream()
                .filter(n -> "TOPIC".equals(n.nodeType()))
                .collect(Collectors.toList());
        assertThat(topicNodes).hasSize(1);

        List<GraphNode> paperNodes = response.nodes().stream()
                .filter(n -> "PAPER".equals(n.nodeType()))
                .collect(Collectors.toList());
        assertThat(paperNodes).hasSize(2);

        long belongsEdges = response.edges().stream()
                .filter(e -> "BELONGS_TO_TOPIC".equals(e.edgeType()))
                .count();
        assertThat(belongsEdges).isEqualTo(2);
    }

    @Test
    void dissimilarPapersFormSeparateClusters() {
        insertPaper(4001L, "transformer attention", "cifar imagenet", "image classification");
        insertPaper(4002L, "graph convolutional network", "molecular dataset", "molecular property prediction");

        GraphResponse response = service.getOrGenerateTopicClusters(3001L, "demo");

        long topicCount = response.nodes().stream()
                .filter(n -> "TOPIC".equals(n.nodeType()))
                .count();
        assertThat(topicCount).isGreaterThanOrEqualTo(2);
    }

    @Test
    void secondCallReturnsCachedGraph() {
        insertPaper(4001L, "transformer attention", "cifar imagenet", "image classification");
        insertPaper(4002L, "transformer attention", "cifar imagenet", "image classification");

        GraphResponse first = service.getOrGenerateTopicClusters(3001L, "demo");
        GraphResponse second = service.getOrGenerateTopicClusters(3001L, "demo");

        assertThat(first.generated()).isTrue();
        assertThat(second.generated()).isFalse();
        assertThat(second.nodes()).hasSize(first.nodes().size());
        assertThat(second.edges()).hasSize(first.edges().size());
    }

    @Test
    void paperDeletionRemovesItFromTopicGraph() {
        insertPaper(4001L, "transformer attention", "cifar", "image classification");
        insertPaper(4002L, "transformer attention", "cifar", "image classification");
        service.getOrGenerateTopicClusters(3001L, "demo");

        jdbcTemplate.update("delete from papers where id = 4001");

        GraphResponse response = service.getOrGenerateTopicClusters(3001L, "demo");
        long paperCount = response.nodes().stream()
                .filter(n -> "PAPER".equals(n.nodeType()))
                .count();
        assertThat(paperCount).isEqualTo(1);
    }
}