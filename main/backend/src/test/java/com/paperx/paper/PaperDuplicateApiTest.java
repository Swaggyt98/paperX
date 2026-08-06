package com.paperx.paper;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.charset.StandardCharsets;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * PAPER-INT-001 (LOCALA912321-4): re-uploading the same PDF to the same
 * knowledge base must be rejected with PAPER_DUPLICATE, must NOT create a
 * second paper row, and must NOT create a new parse task or RabbitMQ message.
 *
 * Lives in its own class to keep the LOCALA912321-4 scope independent of
 * the in-progress `PaperApiTest` setUp tweaks for the admin whitelist work.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class PaperDuplicateApiTest {
    private final BCryptPasswordEncoder passwordEncoder = new BCryptPasswordEncoder();

    @Autowired
    MockMvc mockMvc;

    @Autowired
    ObjectMapper objectMapper;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @MockBean
    PaperObjectStorage paperObjectStorage;

    @MockBean
    RabbitTemplate rabbitTemplate;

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
                1001L,
                "demo",
                passwordEncoder.encode("password123"),
                "ENABLED",
                true,
                true
        );
        jdbcTemplate.update("insert into roles (id, code, name) values (?, ?, ?)", 2001L, "USER", "User");
        jdbcTemplate.update("insert into user_roles (user_id, role_id) values (?, ?)", 1001L, 2001L);
        jdbcTemplate.update(
                """
                        insert into knowledge_bases
                        (id, owner_id, name, research_area, description, tags_json, visibility, domain, created_at, updated_at)
                        values (?, ?, ?, ?, ?, ?, ?, ?, current_timestamp, current_timestamp)
                        """,
                3001L,
                1001L,
                "LLM Papers",
                "NLP",
                "Owned by demo",
                "[\"llm\"]",
                "PRIVATE",
                "computer-science"
        );
    }

    @Test
    void uploadDuplicatePdfReturnsPaperDuplicateConflict() throws Exception {
        byte[] pdfBytes = "%PDF-1.7\nduplicate-paper-payload".getBytes(StandardCharsets.UTF_8);
        MockMultipartFile first = new MockMultipartFile("file", "dup.pdf", "application/pdf", pdfBytes);
        MockMultipartFile second = new MockMultipartFile("file", "dup.pdf", "application/pdf", pdfBytes);

        mockMvc.perform(multipart("/api/v1/knowledge-bases/{kbId}/papers", 3001L)
                        .file(first)
                        .param("copyrightEnabled", "false")
                        .header("Authorization", "Bearer " + login("demo")))
                .andExpect(status().isBadRequest());

        mockMvc.perform(multipart("/api/v1/knowledge-bases/{kbId}/papers", 3001L)
                        .file(first)
                        .param("copyrightConfirmed", "true")
                        .header("Authorization", "Bearer " + login("demo")))
                .andExpect(status().isOk());

        Integer papersBefore = jdbcTemplate.queryForObject("select count(*) from papers", Integer.class);
        Integer tasksBefore = jdbcTemplate.queryForObject("select count(*) from paper_parse_tasks", Integer.class);

        mockMvc.perform(multipart("/api/v1/knowledge-bases/{kbId}/papers", 3001L)
                        .file(second)
                        .param("copyrightConfirmed", "true")
                        .header("Authorization", "Bearer " + login("demo")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PAPER_DUPLICATE"))
                .andExpect(jsonPath("$.paperId").isNumber())
                .andExpect(jsonPath("$.parseTaskId").isNumber())
                .andExpect(jsonPath("$.paperStatus").exists());

        Integer papersAfter = jdbcTemplate.queryForObject("select count(*) from papers", Integer.class);
        Integer tasksAfter = jdbcTemplate.queryForObject("select count(*) from paper_parse_tasks", Integer.class);
        assertThat(papersAfter).isEqualTo(papersBefore);
        assertThat(tasksAfter).isEqualTo(tasksBefore);
    }

    private String login(String username) throws Exception {
        String response = mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "username", username,
                                "password", "password123"
                        ))))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        JsonNode root = objectMapper.readTree(response);
        return root.get("accessToken").asText();
    }
}