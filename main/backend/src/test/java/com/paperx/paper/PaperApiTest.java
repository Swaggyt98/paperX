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
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class PaperApiTest {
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
        jdbcTemplate.update("delete from paper_parse_tasks");
        jdbcTemplate.update("delete from papers");
        jdbcTemplate.update("delete from knowledge_bases");
        jdbcTemplate.update("delete from user_roles");
        jdbcTemplate.update("delete from login_sessions");
        jdbcTemplate.update("delete from roles");
        jdbcTemplate.update("delete from users");

        jdbcTemplate.update(
                "insert into users (id, username, password_hash, status, paid_enabled, created_at) values (?, ?, ?, ?, ?, current_timestamp)",
                1001L,
                "demo",
                passwordEncoder.encode("password123"),
                "ENABLED",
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
    void uploadPdfStoresFileCreatesPaperAndSendsParseTask() throws Exception {
        MockMultipartFile file = new MockMultipartFile(
                "file",
                "attention.pdf",
                "application/pdf",
                "%PDF-1.7\npaper".getBytes()
        );

        mockMvc.perform(multipart("/api/v1/knowledge-bases/{kbId}/papers", 3001L)
                        .file(file)
                        .param("copyrightConfirmed", "true")
                        .header("Authorization", "Bearer " + login("demo")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paperId").isNumber())
                .andExpect(jsonPath("$.parseTaskId").isNumber())
                .andExpect(jsonPath("$.status").value("PROCESSING"));

        Integer paperCount = jdbcTemplate.queryForObject("select count(*) from papers", Integer.class);
        Integer taskCount = jdbcTemplate.queryForObject("select count(*) from paper_parse_tasks", Integer.class);
        assertThat(paperCount).isEqualTo(1);
        assertThat(taskCount).isEqualTo(1);

        ArgumentCaptor<PaperParseMessage> messageCaptor = ArgumentCaptor.forClass(PaperParseMessage.class);
        verify(rabbitTemplate).convertAndSend(eq("paperx.paper.parse"), eq("paper.parse.requested"), messageCaptor.capture());
        assertThat(messageCaptor.getValue().paperId()).isNotNull();
        assertThat(messageCaptor.getValue().knowledgeBaseId()).isEqualTo(3001L);

        ArgumentCaptor<String> objectKeyCaptor = ArgumentCaptor.forClass(String.class);
        verify(paperObjectStorage).store(objectKeyCaptor.capture(), eq(file));
        assertThat(objectKeyCaptor.getValue()).endsWith("/attention.pdf");
    }

    @Test
    void uploadRequiresCopyrightConfirmation() throws Exception {
        MockMultipartFile file = new MockMultipartFile(
                "file",
                "attention.pdf",
                "application/pdf",
                "%PDF-1.7\npaper".getBytes()
        );

        mockMvc.perform(multipart("/api/v1/knowledge-bases/{kbId}/papers", 3001L)
                        .file(file)
                        .param("copyrightConfirmed", "false")
                        .header("Authorization", "Bearer " + login("demo")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PAPER_COPYRIGHT_REQUIRED"));
    }

    @Test
    void uploadRejectsNonPdfFile() throws Exception {
        MockMultipartFile file = new MockMultipartFile(
                "file",
                "notes.txt",
                "text/plain",
                "not a pdf".getBytes()
        );

        mockMvc.perform(multipart("/api/v1/knowledge-bases/{kbId}/papers", 3001L)
                        .file(file)
                        .param("copyrightConfirmed", "true")
                        .header("Authorization", "Bearer " + login("demo")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PAPER_TYPE_INVALID"));
    }

    private String login(String username) throws Exception {
        String response = mockMvc.perform(post("/api/v1/auth/login")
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
