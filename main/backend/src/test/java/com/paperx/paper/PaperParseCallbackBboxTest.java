package com.paperx.paper;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class PaperParseCallbackBboxTest {

    private final BCryptPasswordEncoder passwordEncoder = new BCryptPasswordEncoder();

    @Autowired MockMvc mockMvc;
    @Autowired ObjectMapper objectMapper;
    @Autowired JdbcTemplate jdbcTemplate;
    @MockBean RabbitTemplate rabbitTemplate;

    @BeforeEach
    void setUp() {
        jdbcTemplate.update("delete from paper_paragraphs");
        jdbcTemplate.update("delete from paper_parse_tasks");
        jdbcTemplate.update("delete from papers");
        jdbcTemplate.update("delete from graph_nodes");
        jdbcTemplate.update("delete from graph_edges");
        jdbcTemplate.update("delete from knowledge_bases");
        jdbcTemplate.update("delete from user_roles");
        jdbcTemplate.update("delete from login_sessions");
        jdbcTemplate.update("delete from roles");
        jdbcTemplate.update("delete from deletion_checks");
        jdbcTemplate.update("delete from deletion_jobs");
        jdbcTemplate.update("delete from users");

        jdbcTemplate.update(
                "insert into users (id, username, password_hash, status, paid_enabled, whitelist_enabled, created_at) values (?, ?, ?, ?, ?, ?, current_timestamp)",
                1001L, "demo", passwordEncoder.encode("password123"), "ENABLED", true, true);
        jdbcTemplate.update("insert into roles (id, code, name) values (?, ?, ?)", 2001L, "USER", "User");
        jdbcTemplate.update("insert into user_roles (user_id, role_id) values (?, ?)", 1001L, 2001L);
        jdbcTemplate.update(
                """
                        insert into knowledge_bases
                        (id, owner_id, name, research_area, description, tags_json, visibility, domain, created_at, updated_at)
                        values (?, ?, ?, ?, ?, ?, ?, ?, current_timestamp, current_timestamp)
                        """,
                3001L, 1001L, "LLM Papers", "NLP", "Owned by demo", "[\"llm\"]", "PRIVATE", "computer-science");
        jdbcTemplate.update(
                """
                        insert into papers
                        (id, knowledge_base_id, owner_id, original_filename, object_key, content_type, file_size, status, created_at)
                        values (?, ?, ?, ?, ?, ?, ?, ?, current_timestamp)
                        """,
                4001L, 3001L, 1001L, "sample.pdf", "knowledge-bases/3001/papers/test/sample.pdf", "application/pdf", 100L, "PROCESSING");
        jdbcTemplate.update(
                "insert into paper_parse_tasks (id, paper_id, status, created_at) values (?, ?, ?, current_timestamp)",
                5001L, 4001L, "PENDING");
    }

    @Test
    void successCallbackPersistsBboxJsonForEachParagraph() throws Exception {
        Map<String, Object> first = new HashMap<>();
        first.put("pageNo", 1);
        first.put("paragraphIndex", 0);
        first.put("text", "First paragraph.");
        first.put("bbox", List.of(100.0, 200.0, 300.0, 400.0));
        Map<String, Object> second = new HashMap<>();
        second.put("pageNo", 2);
        second.put("paragraphIndex", 0);
        second.put("text", "Second paragraph.");
        second.put("bbox", List.of(150.0, 250.0, 350.0, 450.0));

        Map<String, Object> body = new HashMap<>();
        body.put("status", "SUCCEEDED");
        body.put("pageCount", 2);
        body.put("paragraphCount", 2);
        body.put("paragraphs", List.of(first, second));

        mockMvc.perform(post("/api/v1/internal/paper-parse-tasks/{taskId}/callback", 5001L)
                        .header("X-PaperX-Internal-Token", "test-internal-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isOk());

        String firstBbox = jdbcTemplate.queryForObject(
                "select bbox_json from paper_paragraphs where paper_id = 4001 and page_no = 1",
                String.class);
        assertThat(firstBbox).contains("100.0").contains("200.0").contains("300.0").contains("400.0");

        String secondBbox = jdbcTemplate.queryForObject(
                "select bbox_json from paper_paragraphs where paper_id = 4001 and page_no = 2",
                String.class);
        assertThat(secondBbox).contains("150.0").contains("250.0").contains("350.0").contains("450.0");
    }

    @Test
    void successCallbackAcceptsNullBboxAndStoresJsonNull() throws Exception {
        Map<String, Object> paragraph = new HashMap<>();
        paragraph.put("pageNo", 1);
        paragraph.put("paragraphIndex", 0);
        paragraph.put("text", "Paragraph without bbox.");
        paragraph.put("bbox", null);

        Map<String, Object> body = new HashMap<>();
        body.put("status", "SUCCEEDED");
        body.put("pageCount", 1);
        body.put("paragraphCount", 1);
        body.put("paragraphs", List.of(paragraph));

        mockMvc.perform(post("/api/v1/internal/paper-parse-tasks/{taskId}/callback", 5001L)
                        .header("X-PaperX-Internal-Token", "test-internal-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isOk());

        Object firstBbox = jdbcTemplate.queryForObject(
                "select bbox_json from paper_paragraphs where paper_id = 4001",
                Object.class);
        assertThat(firstBbox).isNull();
    }
}