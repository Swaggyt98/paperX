package com.paperx.paper;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class PaperInternalApiTest {
    private static final String TOKEN = "test-internal-token";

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
        jdbcTemplate.update("delete from knowledge_bases");
        jdbcTemplate.update("delete from user_roles");
        jdbcTemplate.update("delete from login_sessions");
        jdbcTemplate.update("delete from roles");
        jdbcTemplate.update("delete from deletion_checks");
        jdbcTemplate.update("delete from deletion_jobs");
        jdbcTemplate.update("delete from users");

        jdbcTemplate.update(
                "insert into users (id, username, password_hash, status, paid_enabled, whitelist_enabled, created_at) values (1001, 'demo', 'hash', 'ENABLED', true, true, current_timestamp)"
        );
        jdbcTemplate.update(
                "insert into knowledge_bases (id, owner_id, name, research_area, description, tags_json, visibility, domain, is_builtin, created_at, updated_at) values (3001, 1001, 'LLM Papers', 'NLP', '', '[]', 'PRIVATE', 'computer-science', false, current_timestamp, current_timestamp)"
        );
        jdbcTemplate.update(
                "insert into papers (id, knowledge_base_id, owner_id, original_filename, object_key, content_type, file_size, status, created_at) values (4001, 3001, 1001, 'sample.pdf', 'sample.pdf', 'application/pdf', 100, 'PARSED', current_timestamp)"
        );
        jdbcTemplate.update(
                "insert into paper_paragraphs (id, paper_id, page_no, paragraph_index, text, created_at) values (7002, 4001, 2, 0, 'Second page.', current_timestamp), (7001, 4001, 1, 0, 'First page.', current_timestamp)"
        );
    }

    @Test
    void paragraphSourceRequiresInternalToken() throws Exception {
        mockMvc.perform(get("/api/v1/internal/papers/{paperId}/paragraphs", 4001L))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void paragraphSourceRejectsWrongInternalToken() throws Exception {
        mockMvc.perform(get("/api/v1/internal/papers/{paperId}/paragraphs", 4001L)
                        .header("X-PaperX-Internal-Token", "wrong-token"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void paragraphSourceReturnsOrderedTraceableParagraphs() throws Exception {
        mockMvc.perform(get("/api/v1/internal/papers/{paperId}/paragraphs", 4001L)
                        .header("X-PaperX-Internal-Token", TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paperId").value(4001))
                .andExpect(jsonPath("$.knowledgeBaseId").value(3001))
                .andExpect(jsonPath("$.embeddingStatus").value("NOT_STARTED"))
                .andExpect(jsonPath("$.embeddingVersion").doesNotExist())
                .andExpect(jsonPath("$.paragraphs[0].id").value(7001))
                .andExpect(jsonPath("$.paragraphs[0].pageNo").value(1))
                .andExpect(jsonPath("$.paragraphs[1].id").value(7002));
    }

    @Test
    void embeddingStatusUpdatesDoNotChangeParsedPaperStatus() throws Exception {
        postStatus(Map.of("status", "PROCESSING", "embeddingVersion", "bge-small-zh-v1.5-v1"));
        assertThat(value("embedding_status", String.class)).isEqualTo("PROCESSING");

        postStatus(Map.of(
                "status", "FAILED",
                "embeddingVersion", "bge-small-zh-v1.5-v1",
                "errorCode", "EMB_MILVUS_FAILED",
                "errorMessage", "insert failed"
        ));
        assertThat(value("embedding_status", String.class)).isEqualTo("FAILED");
        assertThat(value("embedding_error_code", String.class)).isEqualTo("EMB_MILVUS_FAILED");
        assertThat(value("embedding_error_message", String.class)).isEqualTo("insert failed");
        assertThat(value("indexed_at", java.sql.Timestamp.class)).isNull();

        postStatus(Map.of("status", "PROCESSING", "embeddingVersion", "bge-small-zh-v1.5-v1"));
        postStatus(Map.of("status", "SUCCEEDED", "embeddingVersion", "bge-small-zh-v1.5-v1"));
        assertThat(value("embedding_status", String.class)).isEqualTo("SUCCEEDED");
        assertThat(value("embedding_version", String.class)).isEqualTo("bge-small-zh-v1.5-v1");
        assertThat(value("indexed_at", java.sql.Timestamp.class)).isNotNull();
        assertThat(value("status", String.class)).isEqualTo("PARSED");

        mockMvc.perform(get("/api/v1/internal/papers/{paperId}/paragraphs", 4001L)
                        .header("X-PaperX-Internal-Token", TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.embeddingStatus").value("SUCCEEDED"))
                .andExpect(jsonPath("$.embeddingVersion").value("bge-small-zh-v1.5-v1"));
    }

    @Test
    void embeddingStatusRejectsUnsupportedState() throws Exception {
        mockMvc.perform(post("/api/v1/internal/papers/{paperId}/embedding-status", 4001L)
                        .header("X-PaperX-Internal-Token", TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "status", "PENDING",
                                "embeddingVersion", "bge-small-zh-v1.5-v1"
                        ))))
                .andExpect(status().isBadRequest());
    }

    @Test
    void failedEmbeddingStatusRequiresDiagnosticFields() throws Exception {
        mockMvc.perform(post("/api/v1/internal/papers/{paperId}/embedding-status", 4001L)
                        .header("X-PaperX-Internal-Token", TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "status", "FAILED",
                                "embeddingVersion", "bge-small-zh-v1.5-v1"
                        ))))
                .andExpect(status().isBadRequest());
    }

    @Test
    void embeddingStatusRequiresVersion() throws Exception {
        mockMvc.perform(post("/api/v1/internal/papers/{paperId}/embedding-status", 4001L)
                        .header("X-PaperX-Internal-Token", TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("status", "PROCESSING"))))
                .andExpect(status().isBadRequest());
    }

    private void postStatus(Map<String, String> payload) throws Exception {
        mockMvc.perform(post("/api/v1/internal/papers/{paperId}/embedding-status", 4001L)
                        .header("X-PaperX-Internal-Token", TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(payload)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accepted").value(true));
    }

    private <T> T value(String column, Class<T> type) {
        return jdbcTemplate.queryForObject("select " + column + " from papers where id = 4001", type);
    }
}
