package com.paperx.paper;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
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
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class PaperStructuredCardCallbackApiTest {

    private final BCryptPasswordEncoder passwordEncoder = new BCryptPasswordEncoder();

    @Autowired MockMvc mockMvc;
    @Autowired ObjectMapper objectMapper;
    @Autowired JdbcTemplate jdbcTemplate;
    @Autowired PaperStructuredCardService cardService;

    private static final String INTERNAL_TOKEN = "test-internal-token";
    private static final long PAPER_ID = 4001L;

    @BeforeEach
    void setUp() {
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
                1001L, "demo", passwordEncoder.encode("password123"), "ENABLED", true, true);
        jdbcTemplate.update("insert into roles (id, code, name) values (?, ?, ?)", 2001L, "USER", "User");
        jdbcTemplate.update("insert into user_roles (user_id, role_id) values (?, ?)", 1001L, 2001L);
        jdbcTemplate.update(
                """
                        insert into knowledge_bases
                        (id, owner_id, name, research_area, description, tags_json, visibility, domain, created_at, updated_at)
                        values (?, ?, ?, ?, ?, ?, ?, ?, current_timestamp, current_timestamp)
                        """,
                3001L, 1001L, "kb", "ml", null, "[]", "PRIVATE", "ml");
                3001L, 1001L, "kb", "ml", "", "[]", "PRIVATE", "cs");
        jdbcTemplate.update(
                """
                        insert into papers
                        (id, knowledge_base_id, owner_id, original_filename, object_key, content_type, file_size, status, page_count, created_at, tags_json)
                        values (?, ?, ?, ?, ?, ?, ?, ?, ?, current_timestamp, ?)
                        """,
                PAPER_ID, 3001L, 1001L, "p.pdf", "k/p.pdf", "application/pdf", 100L, "PARSED", 1, "[]");
        cardService.initPending(PAPER_ID);
    }

    @Test
    void succeededCallbackPersistsCard() throws Exception {
        Map<String, Object> body = new HashMap<>();
        body.put("status", "SUCCEEDED");
        Map<String, Object> fields = new HashMap<>();
        fields.put("researchProblem", "rp");
        fields.put("method", "method");
        fields.put("experimentSetup", "setup");
        fields.put("datasets", "datasets");
        fields.put("baselines", "baselines");
        fields.put("results", "results");
        fields.put("conclusions", "conclusions");
        fields.put("limitations", "limitations");
        fields.put("recommendedQuestions", List.of("q1", "q2"));
        body.put("fields", fields);

        mockMvc.perform(post("/api/v1/internal/papers/{paperId}/structured-card", PAPER_ID)
                        .header("X-PaperX-Internal-Token", INTERNAL_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.saved").value(true));

        var card = cardService.getByPaperId(PAPER_ID).orElseThrow();
        assertThat(card.status()).isEqualTo("SUCCEEDED");
        assertThat(card.method()).isEqualTo("method");
        assertThat(card.recommendedQuestions()).contains("q1").contains("q2");
    }

    @Test
    void failedCallbackPersistsError() throws Exception {
        Map<String, Object> body = new HashMap<>();
        body.put("status", "FAILED");
        body.put("errorCode", "CARD_MODEL_FAILED");
        body.put("errorMessage", "upstream timeout");

        mockMvc.perform(post("/api/v1/internal/papers/{paperId}/structured-card", PAPER_ID)
                        .header("X-PaperX-Internal-Token", INTERNAL_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isOk());

        var card = cardService.getByPaperId(PAPER_ID).orElseThrow();
        assertThat(card.status()).isEqualTo("FAILED");
        assertThat(card.errorCode()).isEqualTo("CARD_MODEL_FAILED");
        assertThat(card.errorMessage()).isEqualTo("upstream timeout");
    }

    @Test
    void unknownErrorCodeReturnsBadRequest() throws Exception {
        Map<String, Object> body = new HashMap<>();
        body.put("status", "FAILED");
        body.put("errorCode", "CARD_OTHER");
        body.put("errorMessage", "boom");

        mockMvc.perform(post("/api/v1/internal/papers/{paperId}/structured-card", PAPER_ID)
                        .header("X-PaperX-Internal-Token", INTERNAL_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("CARD_INVALID_REQUEST"));
    }

    @Test
    void succeededWithoutFieldsReturnsBadRequest() throws Exception {
        Map<String, Object> body = new HashMap<>();
        body.put("status", "SUCCEEDED");

        mockMvc.perform(post("/api/v1/internal/papers/{paperId}/structured-card", PAPER_ID)
                        .header("X-PaperX-Internal-Token", INTERNAL_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("CARD_INVALID_REQUEST"));
    }

    @Test
    void unknownStatusReturnsBadRequest() throws Exception {
        Map<String, Object> body = new HashMap<>();
        body.put("status", "PARTIAL");

        mockMvc.perform(post("/api/v1/internal/papers/{paperId}/structured-card", PAPER_ID)
                        .header("X-PaperX-Internal-Token", INTERNAL_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("CARD_INVALID_REQUEST"));
    }
}
