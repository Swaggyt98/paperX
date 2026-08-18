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
import org.springframework.test.web.servlet.MvcResult;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * MockMvc test for the {@code POST /api/v1/internal/paper-parse-tasks/{taskId}/callback/v2}
 * route added in spec 2026-08-18 PDF Parser v2. Wires the previously-dead
 * {@link PaperParseCallbackDtos.PaperParseResultDto} to the service-layer
 * {@link PaperService#handleParseSuccess} so the AI worker can land Docling
 * artefacts (figures / tables / formulas) on the carrying tables.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class PaperParseCallbackV2ControllerTest {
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
        jdbcTemplate.update("delete from paper_figures");
        jdbcTemplate.update("delete from paper_tables");
        jdbcTemplate.update("delete from paper_formulas");
        jdbcTemplate.update("delete from paper_paragraphs");
        jdbcTemplate.update("delete from paper_structured_cards");
        jdbcTemplate.update("delete from paper_parse_tasks");
        jdbcTemplate.update("delete from graph_edges");
        jdbcTemplate.update("delete from graph_nodes");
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
        // Seed an existing paragraph so we can verify parsed_by stamping.
        jdbcTemplate.update(
                "insert into paper_paragraphs (paper_id, page_no, paragraph_index, text, created_at) values (?, ?, ?, ?, current_timestamp)",
                4001L, 1, 0, "Body text.");
    }

    @Test
    void v2CallbackWritesArtefactsAndStampsParser() throws Exception {
        java.util.Map<String, Object> payload = new java.util.LinkedHashMap<>();
        payload.put("pageCount", 1);
        payload.put("paragraphCount", 1);
        payload.put("pages", List.of());
        payload.put("paragraphs", List.of(java.util.Map.of(
                "pageNo", 1,
                "paragraphIndex", 0,
                "text", "Body text."
        )));
        payload.put("parseQuality", "OK");
        payload.put("tables", List.of(java.util.Map.of(
                "tableNo", 1,
                "caption", "Tbl 1",
                "pageNo", 1,
                "bbox", List.of(0.0, 0.0, 200.0, 80.0),
                "rows", List.of(List.of("a", "b"))
        )));
        payload.put("figures", List.of(java.util.Map.of(
                "figureNo", 1,
                "caption", "Fig 1",
                "pageNo", 1,
                "bbox", List.of(0.0, 0.0, 100.0, 100.0)
        )));
        payload.put("formulas", List.of(java.util.Map.of(
                "formulaNo", 1,
                "pageNo", 1,
                "bbox", List.of(10.0, 10.0, 30.0, 12.0),
                "latex", "x^2",
                "displayMode", "display"
        )));
        payload.put("parserUsed", "DOCLING");
        payload.put("parserQualityWarnings", List.of("low_text_density"));
        payload.put("tablesConfidence", 0.85);
        payload.put("formulaExtractionRate", 0.5);
        payload.put("fileEtag", "etag-final");

        MvcResult result = mockMvc.perform(post("/api/v1/internal/paper-parse-tasks/{taskId}/callback/v2", 5001L)
                        .header("X-PaperX-Internal-Token", "test-internal-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(payload)))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.success").value(true))
                .andReturn();

        assertThat(result.getResponse().getContentAsString()).contains("\"success\":true");

        // 1 row per carrying table.
        Integer figCount = jdbcTemplate.queryForObject(
                "select count(*) from paper_figures where paper_id = ?", Integer.class, 4001L);
        Integer tblCount = jdbcTemplate.queryForObject(
                "select count(*) from paper_tables where paper_id = ?", Integer.class, 4001L);
        Integer fmlCount = jdbcTemplate.queryForObject(
                "select count(*) from paper_formulas where paper_id = ?", Integer.class, 4001L);
        assertThat(figCount).isEqualTo(1);
        assertThat(tblCount).isEqualTo(1);
        assertThat(fmlCount).isEqualTo(1);

        // papers.file_etag matches the payload.
        String fileEtag = jdbcTemplate.queryForObject(
                "select file_etag from papers where id = ?", String.class, 4001L);
        assertThat(fileEtag).isEqualTo("etag-final");

        // paper_paragraphs.parsed_by reflects parserUsed.
        String parsedBy = jdbcTemplate.queryForObject(
                "select parsed_by from paper_paragraphs where paper_id = ? limit 1",
                String.class, 4001L);
        assertThat(parsedBy).isEqualTo("DOCLING");

        // Task flips to SUCCEEDED.
        String taskStatus = jdbcTemplate.queryForObject(
                "select status from paper_parse_tasks where id = ?", String.class, 5001L);
        assertThat(taskStatus).isEqualTo("SUCCEEDED");
    }
}
