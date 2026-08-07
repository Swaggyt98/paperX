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
class GraphMethodTaskDatasetTest {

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
                3001L, 1001L, "MTD KB", "NLP", null, "[]", "PRIVATE", "computer-science");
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
    void emptyKbReturnsEmptyMtdGraph() {
        GraphResponse response = service.getOrGenerateMethodTaskDataset(3001L, "demo");
        assertThat(response.nodes()).isEmpty();
        assertThat(response.edges()).isEmpty();
        assertThat(response.generated()).isTrue();
    }

    @Test
    void derivesMethodTaskDatasetNodesAndEdges() {
        insertPaper(4001L, "transformer attention mechanism", "cifar imagenet", "image classification benchmark");
        insertPaper(4002L, "graph convolutional network", "molecular dataset", "molecular property prediction");

        GraphResponse response = service.getOrGenerateMethodTaskDataset(3001L, "demo");
        assertThat(response.generated()).isTrue();

        List<GraphNode> methodNodes = response.nodes().stream()
                .filter(n -> "METHOD".equals(n.nodeType()))
                .collect(Collectors.toList());
        List<GraphNode> taskNodes = response.nodes().stream()
                .filter(n -> "TASK".equals(n.nodeType()))
                .collect(Collectors.toList());
        List<GraphNode> datasetNodes = response.nodes().stream()
                .filter(n -> "DATASET".equals(n.nodeType()))
                .collect(Collectors.toList());
        List<GraphNode> paperNodes = response.nodes().stream()
                .filter(n -> "PAPER".equals(n.nodeType()))
                .collect(Collectors.toList());

        assertThat(methodNodes).isNotEmpty();
        assertThat(taskNodes).isNotEmpty();
        assertThat(datasetNodes).isNotEmpty();
        assertThat(paperNodes).hasSize(2);

        long usesMethodCount = response.edges().stream()
                .filter(e -> "USES_METHOD".equals(e.edgeType())).count();
        long addressesTaskCount = response.edges().stream()
                .filter(e -> "ADDRESSES_TASK".equals(e.edgeType())).count();
        long usesDatasetCount = response.edges().stream()
                .filter(e -> "USES_DATASET".equals(e.edgeType())).count();

        assertThat(usesMethodCount).isGreaterThanOrEqualTo(2);
        assertThat(addressesTaskCount).isGreaterThanOrEqualTo(2);
        assertThat(usesDatasetCount).isGreaterThanOrEqualTo(2);
    }

    @Test
    void sharedMethodAcrossPapersCreatesOneMethodNode() {
        insertPaper(4001L, "transformer attention", "cifar", "image classification");
        insertPaper(4002L, "transformer attention", "imagenet", "image classification");
        insertPaper(4003L, "graph convolution", "molecular", "molecular prediction");

        GraphResponse response = service.getOrGenerateMethodTaskDataset(3001L, "demo");

        long transformerNodes = response.nodes().stream()
                .filter(n -> "METHOD".equals(n.nodeType()))
                .filter(n -> n.label().contains("transformer"))
                .count();
        assertThat(transformerNodes).isEqualTo(1);

        long usesTransformer = response.edges().stream()
                .filter(e -> "USES_METHOD".equals(e.edgeType()))
                .filter(e -> {
                    Long target = e.targetId();
                    return response.nodes().stream().anyMatch(n -> n.id().equals(target) && n.label().contains("transformer"));
                })
                .count();
        assertThat(usesTransformer).isEqualTo(2);
    }

    @Test
    void secondCallReturnsCachedGraph() {
        insertPaper(4001L, "transformer attention", "cifar", "image classification");
        insertPaper(4002L, "graph convolution", "molecular", "molecular prediction");

        GraphResponse first = service.getOrGenerateMethodTaskDataset(3001L, "demo");
        GraphResponse second = service.getOrGenerateMethodTaskDataset(3001L, "demo");

        assertThat(first.generated()).isTrue();
        assertThat(second.generated()).isFalse();
        assertThat(second.nodes()).hasSize(first.nodes().size());
        assertThat(second.edges()).hasSize(first.edges().size());
    }
}