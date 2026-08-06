package com.paperx.paper;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.util.Map;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.doThrow;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class PaperParseCallbackApiTest {
    private final BCryptPasswordEncoder passwordEncoder = new BCryptPasswordEncoder();

    @Autowired
    MockMvc mockMvc;

    @Autowired
    ObjectMapper objectMapper;

    @Autowired
    JdbcTemplate jdbcTemplate;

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
        jdbcTemplate.update(
                """
                        insert into papers
                        (id, knowledge_base_id, owner_id, original_filename, object_key, content_type, file_size, status, created_at)
                        values (?, ?, ?, ?, ?, ?, ?, ?, current_timestamp)
                        """,
                4001L,
                3001L,
                1001L,
                "sample.pdf",
                "knowledge-bases/3001/papers/test/sample.pdf",
                "application/pdf",
                100L,
                "PROCESSING"
        );
        jdbcTemplate.update(
                "insert into paper_parse_tasks (id, paper_id, status, created_at) values (?, ?, ?, current_timestamp)",
                5001L,
                4001L,
                "PENDING"
        );
    }

    @Test
    void parseFailureCallbackMarksPaperAndTaskFailed() throws Exception {
        mockMvc.perform(post("/api/v1/internal/paper-parse-tasks/{taskId}/callback", 5001L)
                        .header("X-PaperX-Internal-Token", "test-internal-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "status", "FAILED",
                                "errorCode", "PARSER_FAILED",
                                "errorMessage", "fallback parser failed"
                        ))))
                .andExpect(status().isOk());

        String paperStatus = jdbcTemplate.queryForObject("select status from papers where id = 4001", String.class);
        String taskStatus = jdbcTemplate.queryForObject("select status from paper_parse_tasks where id = 5001", String.class);
        String errorCode = jdbcTemplate.queryForObject("select error_code from paper_parse_tasks where id = 5001", String.class);

        assertThat(paperStatus).isEqualTo("FAILED");
        assertThat(taskStatus).isEqualTo("FAILED");
        assertThat(errorCode).isEqualTo("PARSER_FAILED");
        verifyNoInteractions(rabbitTemplate);
    }

    @Test
    void parseSuccessCallbackMarksPaperAndTaskParsed() throws Exception {
        mockMvc.perform(post("/api/v1/internal/paper-parse-tasks/{taskId}/callback", 5001L)
                        .header("X-PaperX-Internal-Token", "test-internal-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "status", "SUCCEEDED",
                                "pageCount", 3,
                                "paragraphCount", 2,
                                "paragraphs", List.of(
                                        Map.of(
                                                "pageNo", 1,
                                                "paragraphIndex", 0,
                                                "text", "First parsed paragraph."
                                        ),
                                        Map.of(
                                                "pageNo", 2,
                                                "paragraphIndex", 0,
                                                "text", "Second parsed paragraph."
                                        )
                                )
                        ))))
                .andExpect(status().isOk());

        String paperStatus = jdbcTemplate.queryForObject("select status from papers where id = 4001", String.class);
        String taskStatus = jdbcTemplate.queryForObject("select status from paper_parse_tasks where id = 5001", String.class);
        Integer pageCount = jdbcTemplate.queryForObject("select page_count from papers where id = 4001", Integer.class);
        Integer paragraphCount = jdbcTemplate.queryForObject("select paragraph_count from paper_parse_tasks where id = 5001", Integer.class);
        Integer storedParagraphCount = jdbcTemplate.queryForObject(
                "select count(*) from paper_paragraphs where paper_id = 4001",
                Integer.class
        );
        String firstParagraph = jdbcTemplate.queryForObject(
                "select text from paper_paragraphs where paper_id = 4001 and page_no = 1 and paragraph_index = 0",
                String.class
        );
        String embeddingStatus = jdbcTemplate.queryForObject(
                "select embedding_status from papers where id = 4001",
                String.class
        );

        assertThat(paperStatus).isEqualTo("PARSED");
        assertThat(taskStatus).isEqualTo("SUCCEEDED");
        assertThat(pageCount).isEqualTo(3);
        assertThat(paragraphCount).isEqualTo(2);
        assertThat(storedParagraphCount).isEqualTo(2);
        assertThat(firstParagraph).isEqualTo("First parsed paragraph.");
        assertThat(embeddingStatus).isEqualTo("PENDING");
        verify(rabbitTemplate).convertAndSend(
                "paperx.paper.embedding",
                "paper.embedding.requested",
                new PaperEmbeddingMessage(4001L, 3001L, "bge-small-zh-v1.5-v1")
        );
    }

    @Test
    void duplicateParseSuccessDoesNotResetEmbeddingOrReplaceParagraphs() throws Exception {
        Map<String, Object> firstResult = Map.of(
                "status", "SUCCEEDED",
                "pageCount", 1,
                "paragraphCount", 1,
                "paragraphs", List.of(Map.of(
                        "pageNo", 1,
                        "paragraphIndex", 0,
                        "text", "Original paragraph."
                ))
        );
        postCallback(firstResult);
        Long paragraphId = jdbcTemplate.queryForObject(
                "select id from paper_paragraphs where paper_id = 4001",
                Long.class
        );
        jdbcTemplate.update(
                "update papers set embedding_status = 'SUCCEEDED', embedding_version = 'bge-small-zh-v1.5-v1', indexed_at = current_timestamp where id = 4001"
        );

        postCallback(Map.of(
                "status", "SUCCEEDED",
                "pageCount", 2,
                "paragraphCount", 1,
                "paragraphs", List.of(Map.of(
                        "pageNo", 2,
                        "paragraphIndex", 0,
                        "text", "Redelivered paragraph."
                ))
        ));

        assertThat(jdbcTemplate.queryForObject(
                "select id from paper_paragraphs where paper_id = 4001",
                Long.class
        )).isEqualTo(paragraphId);
        assertThat(jdbcTemplate.queryForObject(
                "select text from paper_paragraphs where paper_id = 4001",
                String.class
        )).isEqualTo("Original paragraph.");
        assertThat(jdbcTemplate.queryForObject(
                "select embedding_status from papers where id = 4001",
                String.class
        )).isEqualTo("SUCCEEDED");
        assertThat(jdbcTemplate.queryForObject(
                "select embedding_version from papers where id = 4001",
                String.class
        )).isEqualTo("bge-small-zh-v1.5-v1");
        verify(rabbitTemplate, times(1)).convertAndSend(
                "paperx.paper.embedding",
                "paper.embedding.requested",
                new PaperEmbeddingMessage(4001L, 3001L, "bge-small-zh-v1.5-v1")
        );
    }

    @Test
    void failureAfterSuccessfulCallbackDoesNotOverwriteCompletedParse() throws Exception {
        postCallback(Map.of(
                "status", "SUCCEEDED",
                "pageCount", 1,
                "paragraphCount", 1,
                "paragraphs", List.of(Map.of(
                        "pageNo", 1,
                        "paragraphIndex", 0,
                        "text", "Committed paragraph."
                ))
        ));

        postCallback(Map.of(
                "status", "FAILED",
                "errorCode", "PARSER_FAILED",
                "errorMessage", "transient retry failure"
        ));

        assertThat(jdbcTemplate.queryForObject(
                "select status from paper_parse_tasks where id = 5001",
                String.class
        )).isEqualTo("SUCCEEDED");
        assertThat(jdbcTemplate.queryForObject(
                "select status from papers where id = 4001",
                String.class
        )).isEqualTo("PARSED");
        assertThat(jdbcTemplate.queryForObject(
                "select text from paper_paragraphs where paper_id = 4001",
                String.class
        )).isEqualTo("Committed paragraph.");
        verify(rabbitTemplate, times(1)).convertAndSend(
                "paperx.paper.embedding",
                "paper.embedding.requested",
                new PaperEmbeddingMessage(4001L, 3001L, "bge-small-zh-v1.5-v1")
        );
    }

    @Test
    void internalParseCallbackRejectsMissingServiceToken() throws Exception {
        mockMvc.perform(post("/api/v1/internal/paper-parse-tasks/{taskId}/callback", 5001L)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "status", "FAILED",
                                "errorCode", "PARSER_FAILED",
                                "errorMessage", "fallback parser failed"
                        ))))
                .andExpect(status().isUnauthorized());

        String taskStatus = jdbcTemplate.queryForObject("select status from paper_parse_tasks where id = 5001", String.class);
        assertThat(taskStatus).isEqualTo("PENDING");
    }

    @Test
    void embeddingPublishFailureDoesNotUndoCommittedParseSuccess() throws Exception {
        doThrow(new org.springframework.amqp.AmqpException("rabbit unavailable"))
                .when(rabbitTemplate)
                .convertAndSend(
                        "paperx.paper.embedding",
                        "paper.embedding.requested",
                        new PaperEmbeddingMessage(4001L, 3001L, "bge-small-zh-v1.5-v1")
                );

        mockMvc.perform(post("/api/v1/internal/paper-parse-tasks/{taskId}/callback", 5001L)
                        .header("X-PaperX-Internal-Token", "test-internal-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "status", "SUCCEEDED",
                                "pageCount", 1,
                                "paragraphCount", 1,
                                "paragraphs", List.of(Map.of(
                                        "pageNo", 1,
                                        "paragraphIndex", 0,
                                        "text", "Committed paragraph."
                                ))
                        ))))
                .andExpect(status().isOk());

        assertThat(jdbcTemplate.queryForObject("select status from papers where id = 4001", String.class))
                .isEqualTo("PARSED");
        assertThat(jdbcTemplate.queryForObject("select embedding_status from papers where id = 4001", String.class))
                .isEqualTo("FAILED");
        assertThat(jdbcTemplate.queryForObject("select embedding_error_code from papers where id = 4001", String.class))
                .isEqualTo("EMB_PUBLISH_FAILED");
    }

    private void postCallback(Map<String, Object> payload) throws Exception {
        mockMvc.perform(post("/api/v1/internal/paper-parse-tasks/{taskId}/callback", 5001L)
                        .header("X-PaperX-Internal-Token", "test-internal-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(payload)))
                .andExpect(status().isOk());
    }
}
