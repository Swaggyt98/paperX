package com.paperx.graph;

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

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class GraphApiTest {

    @Autowired MockMvc mockMvc;
    @Autowired ObjectMapper objectMapper;
    @Autowired JdbcTemplate jdbcTemplate;
    @Autowired GraphService service;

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
            jdbcTemplate.update("update paper_structured_cards set datasets = ? where paper_id = ?", datasets, paperId);
        }
    }

    @Test
    @WithMockUser(username = "demo")
    void getReturnsGeneratedGraph() throws Exception {
        insertPaper(4001L, "Transformer", null, "P1");
        insertPaper(4002L, "Transformer", null, "P2");

        mockMvc.perform(get("/api/v1/knowledge-bases/3001/graphs/paper-relations"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nodes.length()").value(2))
                .andExpect(jsonPath("$.edges.length()").value(1))
                .andExpect(jsonPath("$.generated").value(true))
                .andExpect(jsonPath("$.edges[0].edgeType").value("SAME_METHOD"));
    }

    @Test
    @WithMockUser(username = "demo")
    void getReturnsForbiddenForKbNotOwnedByUser() throws Exception {
        // Create KB owned by a different user
        jdbcTemplate.update(
                "insert into users (id, username, password_hash, status, paid_enabled, whitelist_enabled, created_at) values (?, ?, ?, ?, ?, ?, current_timestamp)",
                9999L, "other", "hash", "ENABLED", true, true);
        jdbcTemplate.update(
                "insert into knowledge_bases (id, owner_id, name, research_area, description, tags_json, visibility, domain, created_at, updated_at) values (?, ?, ?, ?, ?, ?, ?, ?, current_timestamp, current_timestamp)",
                3002L, 9999L, "Other", "X", "Other KB", "[]", "PRIVATE", "x");
        mockMvc.perform(get("/api/v1/knowledge-bases/3002/graphs/paper-relations"))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(username = "demo")
    void graphInt004_paperDeletionClearsGraph() {
        insertPaper(4001L, "Transformer", null, "P1");
        insertPaper(4002L, "Transformer", null, "P2");
        service.getOrGeneratePaperRelations(3001L, "demo");

        jdbcTemplate.update("delete from papers where id = 4001");

        GraphResponse response = service.getOrGeneratePaperRelations(3001L, "demo");
        assertThat(response.nodes()).extracting(GraphNode::paperId).doesNotContain(4001L);
    }
}
