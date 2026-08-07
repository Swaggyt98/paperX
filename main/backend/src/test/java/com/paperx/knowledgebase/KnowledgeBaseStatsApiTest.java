package com.paperx.knowledgebase;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Map;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Integration coverage for {@code GET /api/v1/knowledge-bases/{id}/stats}.
 *
 * <p>KB-STATS-API-001..004 cover the four guarantees of the dashboard:
 * (1) only the owner can read the stats, (2) paper-status counts match the
 * rows the test inserts, (3) QA / retrieval / citation windows respect the
 * seven-day boundary, and (4) a fresh knowledge base returns all-zero
 * counters without requiring any seed data.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class KnowledgeBaseStatsApiTest {
    private final BCryptPasswordEncoder passwordEncoder = new BCryptPasswordEncoder();

    @Autowired
    MockMvc mockMvc;

    @Autowired
    ObjectMapper objectMapper;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @BeforeEach
    void setUp() {
        jdbcTemplate.update("delete from paper_paragraphs");
        jdbcTemplate.update("delete from paper_parse_tasks");
        jdbcTemplate.update("delete from papers");
        jdbcTemplate.update("delete from graph_nodes");
        jdbcTemplate.update("delete from graph_edges");
        jdbcTemplate.update("delete from qa_citations");
        jdbcTemplate.update("delete from retrieval_records");
        jdbcTemplate.update("delete from qa_messages");
        jdbcTemplate.update("delete from qa_sessions");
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
    }

    @Test
    void statsReturnsZerosForEmptyKnowledgeBase() throws Exception {
        insertKnowledgeBase(3001L, 1001L, "Empty");
        String token = login("demo");

        mockMvc.perform(get("/api/v1/knowledge-bases/3001/stats")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.papersTotal").value(0))
                .andExpect(jsonPath("$.papersParsed").value(0))
                .andExpect(jsonPath("$.papersParsing").value(0))
                .andExpect(jsonPath("$.papersFailed").value(0))
                .andExpect(jsonPath("$.parseSuccessRate").value(0.0))
                .andExpect(jsonPath("$.qaSessionsTotal").value(0))
                .andExpect(jsonPath("$.retrievalHits7d").value(0))
                .andExpect(jsonPath("$.citationHitRate7d").value(0.0));
    }

    @Test
    void statsAggregatePaperStatusAndQaWindow() throws Exception {
        insertKnowledgeBase(3002L, 1001L, "Mixed");
        insertPaper(4001L, 3002L, 1001L, "PARSED", "v1");
        insertPaper(4002L, 3002L, 1001L, "PARSED", "v2");
        insertPaper(4003L, 3002L, 1001L, "PROCESSING", "v3");
        insertPaper(4004L, 3002L, 1001L, "FAILED", "v4");

        long recentSession = insertQaSession(5001L, 3002L, 1001L, "Recent");
        long oldSession = insertQaSession(5002L, 3002L, 1001L, "Old");
        long recentAnswered = insertQaMessage(6001L, recentSession, "ASSISTANT", "ANSWERED", Instant.now());
        long oldAnswered = insertQaMessage(6002L, oldSession, "ASSISTANT", "ANSWERED", Instant.now().minusSeconds(60L * 60L * 24L * 30L));
        insertQaMessage(6003L, recentSession, "ASSISTANT", "REFUSED", Instant.now());

        long paragraph1 = insertPaperParagraph(7101L, 4001L, 1, 1, "paragraph-1");
        long paragraph2 = insertPaperParagraph(7102L, 4002L, 1, 1, "paragraph-2");
        insertQaCitation(7001L, recentAnswered, 4001L, paragraph1, 1, "quote");
        insertQaCitation(7002L, recentAnswered, 4002L, paragraph2, 1, "quote");
        insertQaCitation(7003L, oldAnswered, 4001L, paragraph1, 1, "quote");
        insertRetrievalRecord(8001L, recentAnswered, "[1,2]", "[1,2]", Instant.now());
        insertRetrievalRecord(8002L, oldAnswered, "[1]", "[1]", Instant.now().minusSeconds(60L * 60L * 24L * 30L));

        String token = login("demo");

        mockMvc.perform(get("/api/v1/knowledge-bases/3002/stats")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.papersTotal").value(4))
                .andExpect(jsonPath("$.papersParsed").value(2))
                .andExpect(jsonPath("$.papersParsing").value(1))
                .andExpect(jsonPath("$.papersFailed").value(1))
                .andExpect(jsonPath("$.parseSuccessRate").value(0.5))
                .andExpect(jsonPath("$.qaSessionsTotal").value(2))
                .andExpect(jsonPath("$.retrievalHits7d").value(1))
                .andExpect(jsonPath("$.citationHitRate7d").value(1.0));
    }

    @Test
    void statsAreRejectedForNonOwner() throws Exception {
        insertKnowledgeBase(3003L, 1002L, "Foreign");
        String token = login("demo");

        mockMvc.perform(get("/api/v1/knowledge-bases/3003/stats")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("KB_FORBIDDEN"));
    }

    @Test
    void statsRequireAuthentication() throws Exception {
        insertKnowledgeBase(3004L, 1001L, "Private");

        mockMvc.perform(get("/api/v1/knowledge-bases/3004/stats"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH_UNAUTHORIZED"));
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
                "insert into knowledge_bases (id, owner_id, name, research_area, description, tags_json, visibility, domain, created_at, updated_at) values (?, ?, ?, ?, ?, ?, ?, ?, current_timestamp, current_timestamp)",
                id,
                ownerId,
                name,
                "NLP",
                "Stats test seed",
                "[]",
                "PRIVATE",
                "computer-science"
        );
    }

    private void insertPaper(Long id, Long kbId, Long ownerId, String status, String fileHash) {
        jdbcTemplate.update(
                "insert into papers (id, knowledge_base_id, owner_id, original_filename, object_key, content_type, file_size, file_hash, status, created_at) values (?, ?, ?, ?, ?, ?, ?, ?, ?, current_timestamp)",
                id,
                kbId,
                ownerId,
                "paper-" + id + ".pdf",
                "papers/" + id + ".pdf",
                "application/pdf",
                1024L,
                fileHash,
                status
        );
    }

    private long insertPaperParagraph(Long id, Long paperId, int pageNo, int paragraphIndex, String text) {
        jdbcTemplate.update(
                "insert into paper_paragraphs (id, paper_id, page_no, paragraph_index, text, created_at) values (?, ?, ?, ?, ?, current_timestamp)",
                id, paperId, pageNo, paragraphIndex, text
        );
        return id;
    }

    private long insertQaSession(Long id, Long kbId, Long userId, String title) {
        jdbcTemplate.update(
                "insert into qa_sessions (id, knowledge_base_id, user_id, title, created_at, updated_at) values (?, ?, ?, ?, current_timestamp, current_timestamp)",
                id,
                kbId,
                userId,
                title
        );
        return id;
    }

    private long insertQaMessage(Long id, Long sessionId, String role, String status, Instant createdAt) {
        jdbcTemplate.update(
                "insert into qa_messages (id, session_id, role, content, status, created_at) values (?, ?, ?, ?, ?, ?)",
                id,
                sessionId,
                role,
                "stub",
                status,
                Timestamp.from(createdAt)
        );
        return id;
    }

    private void insertQaCitation(Long id, Long messageId, Long paperId, Long paragraphId, int pageNo, String quote) {
        jdbcTemplate.update(
                "insert into qa_citations (id, message_id, paper_id, paragraph_id, page_no, quote_text, support_claim, citation_label) values (?, ?, ?, ?, ?, ?, ?, ?)",
                id,
                messageId,
                paperId,
                paragraphId,
                pageNo,
                quote,
                "support",
                "C" + id
        );
    }

    private void insertRetrievalRecord(Long id, Long messageId, String paperIds, String paragraphIds, Instant createdAt) {
        jdbcTemplate.update(
                "insert into retrieval_records (id, message_id, query, top_k, retrieved_paper_ids, retrieved_paragraph_ids, fallback_used, created_at) values (?, ?, ?, ?, cast(? as json), cast(? as json), ?, ?)",
                id,
                messageId,
                "stub",
                4,
                paperIds,
                paragraphIds,
                false,
                Timestamp.from(createdAt)
        );
    }

    private String login(String username) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType("application/json")
                        .content(objectMapper.writeValueAsString(Map.of(
                                "username", username,
                                "password", "password123"
                        ))))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode root = objectMapper.readTree(result.getResponse().getContentAsString());
        return root.get("accessToken").asText();
    }
}
