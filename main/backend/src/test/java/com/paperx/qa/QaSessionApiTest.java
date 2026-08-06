package com.paperx.qa;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class QaSessionApiTest {
    private final BCryptPasswordEncoder passwordEncoder = new BCryptPasswordEncoder();

    @Autowired
    MockMvc mockMvc;

    @Autowired
    ObjectMapper objectMapper;

    @Autowired
    JdbcTemplate jdbcTemplate;

    String demoToken;
    String otherToken;

    @BeforeEach
    void setUp() throws Exception {
        clearQaTables();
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

        insertUser(1001L, "demo");
        insertUser(1002L, "other");
        jdbcTemplate.update("insert into roles (id, code, name) values (?, ?, ?)", 2001L, "USER", "User");
        jdbcTemplate.update("insert into user_roles (user_id, role_id) values (?, ?)", 1001L, 2001L);
        jdbcTemplate.update("insert into user_roles (user_id, role_id) values (?, ?)", 1002L, 2001L);
        insertKnowledgeBase(3001L, 1001L, "Demo Papers");
        insertKnowledgeBase(3002L, 1002L, "Other Papers");

        demoToken = login("demo");
        otherToken = login("other");
    }

    @AfterEach
    void tearDown() {
        clearQaTables();
    }

    @Test
    void qaApi001CreatesSessionForOwnedKnowledgeBase() throws Exception {
        String response = mockMvc.perform(post("/api/v1/knowledge-bases/{kbId}/qa/sessions", 3001L)
                        .header("Authorization", "Bearer " + demoToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Transformer 方法比较\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sessionId").isNumber())
                .andReturn()
                .getResponse()
                .getContentAsString();

        long sessionId = objectMapper.readTree(response).get("sessionId").asLong();
        Map<String, Object> stored = jdbcTemplate.queryForMap(
                "select knowledge_base_id, user_id, title from qa_sessions where id = ?",
                sessionId
        );
        assertThat(stored)
                .containsEntry("knowledge_base_id", 3001L)
                .containsEntry("user_id", 1001L)
                .containsEntry("title", "Transformer 方法比较");
    }

    @Test
    void listsOwnedKnowledgeBaseSessionsByUpdatedTimeDescending() throws Exception {
        insertSession(6101L, 3001L, 1001L, "Older", "2026-07-20T01:00:00Z", "2026-07-20T02:00:00Z");
        insertSession(6102L, 3001L, 1001L, "Newest", "2026-07-20T03:00:00Z", "2026-07-20T04:00:00Z");
        insertSession(6103L, 3002L, 1002L, "Other user", "2026-07-20T05:00:00Z", "2026-07-20T06:00:00Z");

        mockMvc.perform(get("/api/v1/knowledge-bases/{kbId}/qa/sessions", 3001L)
                        .header("Authorization", "Bearer " + demoToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(2))
                .andExpect(jsonPath("$.list.length()").value(2))
                .andExpect(jsonPath("$.list[0].sessionId").value(6102))
                .andExpect(jsonPath("$.list[0].knowledgeBaseId").value(3001))
                .andExpect(jsonPath("$.list[0].title").value("Newest"))
                .andExpect(jsonPath("$.list[0].createdAt").exists())
                .andExpect(jsonPath("$.list[0].updatedAt").exists())
                .andExpect(jsonPath("$.list[1].sessionId").value(6101));
    }

    @Test
    void listsEqualUpdatedTimesBySessionIdDescending() throws Exception {
        String sameUpdatedAt = "2026-07-20T04:00:00Z";
        insertSession(6101L, 3001L, 1001L, "Lower id", "2026-07-20T01:00:00Z", sameUpdatedAt);
        insertSession(6102L, 3001L, 1001L, "Higher id", "2026-07-20T02:00:00Z", sameUpdatedAt);

        mockMvc.perform(get("/api/v1/knowledge-bases/{kbId}/qa/sessions", 3001L)
                        .header("Authorization", "Bearer " + demoToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.list[0].sessionId").value(6102))
                .andExpect(jsonPath("$.list[1].sessionId").value(6101));
    }

    @Test
    void getsOwnedSessionWithEmptyMessageHistory() throws Exception {
        insertSession(6101L, 3001L, 1001L, "Transformer comparison", "2026-07-20T01:00:00Z", "2026-07-20T02:00:00Z");

        mockMvc.perform(get("/api/v1/qa/sessions/{sessionId}", 6101L)
                        .header("Authorization", "Bearer " + demoToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.session.sessionId").value(6101))
                .andExpect(jsonPath("$.session.knowledgeBaseId").value(3001))
                .andExpect(jsonPath("$.session.title").value("Transformer comparison"))
                .andExpect(jsonPath("$.messages.length()").value(0));
    }

    @Test
    void getsMessagesByCreatedTimeThenIdWithEmptyCitations() throws Exception {
        insertSession(6101L, 3001L, 1001L, "History", "2026-07-20T01:00:00Z", "2026-07-20T02:00:00Z");
        insertMessage(6202L, 6101L, "ASSISTANT", "Answer", "concise", "HIGH", "SUCCEEDED");
        insertMessage(6201L, 6101L, "USER", "Question", null, null, "SUCCEEDED");

        mockMvc.perform(get("/api/v1/qa/sessions/{sessionId}", 6101L)
                        .header("Authorization", "Bearer " + demoToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.messages.length()").value(2))
                .andExpect(jsonPath("$.messages[0].messageId").value(6201))
                .andExpect(jsonPath("$.messages[0].role").value("USER"))
                .andExpect(jsonPath("$.messages[0].content").value("Question"))
                .andExpect(jsonPath("$.messages[0].citations.length()").value(0))
                .andExpect(jsonPath("$.messages[1].messageId").value(6202))
                .andExpect(jsonPath("$.messages[1].answerMode").value("concise"))
                .andExpect(jsonPath("$.messages[1].evidenceLevel").value("HIGH"))
                .andExpect(jsonPath("$.messages[1].status").value("SUCCEEDED"))
                .andExpect(jsonPath("$.messages[1].citations.length()").value(0));
    }

    @Test
    void rejectsMissingSessionTitle() throws Exception {
        mockMvc.perform(post("/api/v1/knowledge-bases/{kbId}/qa/sessions", 3001L)
                        .header("Authorization", "Bearer " + demoToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("REQUEST_INVALID"));
    }

    @Test
    void rejectsSessionTitleLongerThan120Characters() throws Exception {
        mockMvc.perform(post("/api/v1/knowledge-bases/{kbId}/qa/sessions", 3001L)
                        .header("Authorization", "Bearer " + demoToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("title", "x".repeat(121)))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("REQUEST_INVALID"));
    }

    @Test
    void rejectsCreateInOtherUsersKnowledgeBase() throws Exception {
        mockMvc.perform(post("/api/v1/knowledge-bases/{kbId}/qa/sessions", 3002L)
                        .header("Authorization", "Bearer " + demoToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Forbidden\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("KB_FORBIDDEN"));
    }

    @Test
    void rejectsListForOtherUsersKnowledgeBase() throws Exception {
        mockMvc.perform(get("/api/v1/knowledge-bases/{kbId}/qa/sessions", 3002L)
                        .header("Authorization", "Bearer " + demoToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("KB_FORBIDDEN"));
    }

    @Test
    void rejectsGetForOtherUsersSession() throws Exception {
        insertSession(6102L, 3002L, 1002L, "Other user", "2026-07-20T01:00:00Z", "2026-07-20T02:00:00Z");

        mockMvc.perform(get("/api/v1/qa/sessions/{sessionId}", 6102L)
                        .header("Authorization", "Bearer " + demoToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("QA_FORBIDDEN"));
    }

    @Test
    void rejectsSessionWhoseKnowledgeBaseIsNoLongerOwnedBySessionUser() throws Exception {
        insertSession(6102L, 3002L, 1001L, "Mismatched ownership", "2026-07-20T01:00:00Z", "2026-07-20T02:00:00Z");

        mockMvc.perform(get("/api/v1/qa/sessions/{sessionId}", 6102L)
                        .header("Authorization", "Bearer " + demoToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("QA_FORBIDDEN"));
    }

    @Test
    void returnsNotFoundForUnknownSession() throws Exception {
        mockMvc.perform(get("/api/v1/qa/sessions/{sessionId}", 6999L)
                        .header("Authorization", "Bearer " + otherToken))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("QA_SESSION_NOT_FOUND"));
    }

    @Test
    void answerModesUseAllAgentWireValues() throws Exception {
        List<String> expected = List.of(
                "concise",
                "detailed",
                "academic",
                "table_compare",
                "review",
                "experiment_design",
                "evidence_only"
        );
        assertThat(Arrays.stream(QaAnswerMode.values()).map(QaAnswerMode::value))
                .containsExactlyElementsOf(expected);

        for (int index = 0; index < expected.size(); index++) {
            QaAnswerMode mode = QaAnswerMode.values()[index];
            String json = objectMapper.writeValueAsString(mode);
            assertThat(json).isEqualTo("\"" + expected.get(index) + "\"");
            assertThat(objectMapper.readValue(json, QaAnswerMode.class)).isEqualTo(mode);
        }
    }

    private void insertUser(Long id, String username) {
        jdbcTemplate.update(
                "insert into users (id, username, password_hash, status, paid_enabled, whitelist_enabled, created_at) values (?, ?, ?, ?, ?, ?, current_timestamp)",
                id,
                username,
                passwordEncoder.encode("password123"),
                "ENABLED",
                true,
                true
        );
    }

    private void insertKnowledgeBase(Long id, Long ownerId, String name) {
        jdbcTemplate.update(
                """
                        insert into knowledge_bases
                        (id, owner_id, name, research_area, description, tags_json, visibility, domain, created_at, updated_at)
                        values (?, ?, ?, ?, ?, ?, ?, ?, current_timestamp, current_timestamp)
                        """,
                id,
                ownerId,
                name,
                "NLP",
                "QA fixture",
                "[\"qa\"]",
                "PRIVATE",
                "computer-science"
        );
    }

    private void insertSession(
            Long id,
            Long knowledgeBaseId,
            Long userId,
            String title,
            String createdAt,
            String updatedAt
    ) {
        jdbcTemplate.update(
                """
                        insert into qa_sessions
                        (id, knowledge_base_id, user_id, title, created_at, updated_at)
                        values (?, ?, ?, ?, ?, ?)
                        """,
                id,
                knowledgeBaseId,
                userId,
                title,
                Instant.parse(createdAt),
                Instant.parse(updatedAt)
        );
    }

    private void insertMessage(
            Long id,
            Long sessionId,
            String role,
            String content,
            String answerMode,
            String evidenceLevel,
            String status
    ) {
        jdbcTemplate.update(
                """
                        insert into qa_messages
                        (id, session_id, role, content, answer_mode, evidence_level, status, created_at)
                        values (?, ?, ?, ?, ?, ?, ?, ?)
                        """,
                id,
                sessionId,
                role,
                content,
                answerMode,
                evidenceLevel,
                status,
                Instant.parse("2026-07-20T03:00:00Z")
        );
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

    private void clearQaTables() {
        jdbcTemplate.update("delete from retrieval_records");
        jdbcTemplate.update("delete from qa_citations");
        jdbcTemplate.update("delete from qa_messages");
        jdbcTemplate.update("delete from qa_sessions");
    }
}
