package com.paperx.graph;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class GraphApiExpansionTest {

    @Autowired MockMvc mockMvc;
    @Autowired JdbcTemplate jdbcTemplate;
    @Autowired ObjectMapper objectMapper;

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
                3001L, 1001L, "API Test KB", "NLP", null, "[]", "PRIVATE", "computer-science");

        insertPaper(4001L, "image classification benchmark", "transformer attention mechanism", "cifar imagenet");
        insertPaper(4002L, "image classification", "transformer", "cifar");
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
    @WithMockUser(username = "demo")
    void topicClustersEndpointReturnsNodesAndEdges() throws Exception {
        MvcResult result = mockMvc.perform(get("/api/v1/knowledge-bases/3001/graphs/topic-clusters"))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode body = objectMapper.readTree(result.getResponse().getContentAsString());
        assertThat(body.has("nodes")).isTrue();
        assertThat(body.has("edges")).isTrue();
        assertThat(body.has("generated")).isTrue();
    }

    @Test
    @WithMockUser(username = "demo")
    void methodTaskDatasetEndpointReturnsNodesAndEdges() throws Exception {
        MvcResult result = mockMvc.perform(get("/api/v1/knowledge-bases/3001/graphs/method-task-dataset"))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode body = objectMapper.readTree(result.getResponse().getContentAsString());
        assertThat(body.has("nodes")).isTrue();
        assertThat(body.has("edges")).isTrue();
        assertThat(body.has("generated")).isTrue();
    }

    @Test
    @WithMockUser(username = "demo")
    void nodeDetailEndpointReturnsRelatedPapers() throws Exception {
        mockMvc.perform(get("/api/v1/knowledge-bases/3001/graphs/paper-relations"))
                .andExpect(status().isOk());

        Long nodeId = jdbcTemplate.queryForObject(
                "select id from graph_nodes where kb_id = 3001 and node_type = 'PAPER' limit 1",
                Long.class);

        MvcResult result = mockMvc.perform(get("/api/v1/graphs/nodes/" + nodeId))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode body = objectMapper.readTree(result.getResponse().getContentAsString());
        assertThat(body.get("id").asLong()).isEqualTo(nodeId);
        assertThat(body.has("relatedPapers")).isTrue();
        assertThat(body.has("relatedParagraphs")).isTrue();
    }

    @Test
    @WithMockUser(username = "demo")
    void nodeDetailEndpointReturns404ForMissingNode() throws Exception {
        mockMvc.perform(get("/api/v1/graphs/nodes/9999999"))
                .andExpect(status().isNotFound());
    }
}