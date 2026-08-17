package com.paperx.paper;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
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

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class PaperParseCallbackLocationTest {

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
    void successCallbackPersistsSubmittedLocationTree() throws Exception {
        Map<String, Object> location = validLocation();

        callback(location)
                .andExpect(status().isOk());

        String stored = jdbcTemplate.queryForObject(
                "select location_json from paper_paragraphs where paper_id = 4001",
                String.class);
        JsonNode storedTree = objectMapper.readTree(stored);
        assertThat(storedTree).isEqualTo(objectMapper.valueToTree(location));
    }

    @Test
    void successCallbackAcceptsNullLocationAndStoresJsonNull() throws Exception {
        callback(null)
                .andExpect(status().isOk());

        Object stored = jdbcTemplate.queryForObject(
                "select location_json from paper_paragraphs where paper_id = 4001",
                Object.class);
        assertThat(stored).isNull();
    }

    @ParameterizedTest(name = "rejects {0}")
    @MethodSource("invalidLocations")
    void successCallbackRejectsInvalidLocation(String ignored, Map<String, Object> location) throws Exception {
        callback(location)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("REQUEST_INVALID"));

        Integer paragraphCount = jdbcTemplate.queryForObject(
                "select count(*) from paper_paragraphs where paper_id = 4001",
                Integer.class);
        assertThat(paragraphCount).isZero();
    }

    @ParameterizedTest(name = "rejects matching non-positive page {0}")
    @ValueSource(ints = {0, -1})
    void successCallbackRejectsNonPositiveMatchingParagraphPage(int pageNo) throws Exception {
        callback(pageNo, locationWith("pageNo", pageNo))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("REQUEST_INVALID"));

        Integer paragraphCount = jdbcTemplate.queryForObject(
                "select count(*) from paper_paragraphs where paper_id = 4001",
                Integer.class);
        assertThat(paragraphCount).isZero();
    }

    @Test
    void successCallbackRejectsMissingParagraphPageWithLocation() throws Exception {
        callback(null, validLocation())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("REQUEST_INVALID"));

        Integer paragraphCount = jdbcTemplate.queryForObject(
                "select count(*) from paper_paragraphs where paper_id = 4001",
                Integer.class);
        assertThat(paragraphCount).isZero();
    }

    @Test
    void blankSchemaContainsOnlyLocationJsonColumns() {
        Integer locationColumns = jdbcTemplate.queryForObject(
                """
                        select count(*) from information_schema.columns
                        where table_schema = database()
                          and table_name in ('paper_paragraphs', 'qa_citations')
                          and column_name = 'location_json'
                        """,
                Integer.class);
        Integer bboxColumns = jdbcTemplate.queryForObject(
                """
                        select count(*) from information_schema.columns
                        where table_schema = database()
                          and table_name in ('paper_paragraphs', 'qa_citations')
                          and column_name = ?
                        """,
                Integer.class,
                "bbox" + "_json");

        assertThat(locationColumns).isEqualTo(2);
        assertThat(bboxColumns).isZero();
    }

    private org.springframework.test.web.servlet.ResultActions callback(Map<String, Object> location) throws Exception {
        return callback(1, location);
    }

    private org.springframework.test.web.servlet.ResultActions callback(Integer pageNo, Map<String, Object> location) throws Exception {
        Map<String, Object> paragraph = new HashMap<>();
        paragraph.put("pageNo", pageNo);
        paragraph.put("paragraphIndex", 0);
        paragraph.put("text", "First paragraph.");
        paragraph.put("location", location);
        return mockMvc.perform(post("/api/v1/internal/paper-parse-tasks/{taskId}/callback", 5001L)
                .header("X-PaperX-Internal-Token", "test-internal-token")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                        "status", "SUCCEEDED",
                        "pageCount", 1,
                        "paragraphCount", 1,
                        "paragraphs", List.of(paragraph)
                ))));
    }

    private static Stream<Arguments> invalidLocations() {
        return Stream.of(
                Arguments.of("page mismatch", locationWith("pageNo", 2)),
                Arguments.of("missing page box", locationWith("pageBox", null)),
                Arguments.of("reverse page box", locationWith("pageBox", List.of(550.0, 60.0, 50.0, 740.0))),
                Arguments.of("page width inconsistent with box", locationWith("pageWidth", 499.0)),
                Arguments.of("non-positive page width", locationWith("pageWidth", 0.0)),
                Arguments.of("non-positive page height", locationWith("pageHeight", -1.0)),
                Arguments.of("unsupported rotation", locationWith("sourceRotation", 45)),
                Arguments.of("NaN coordinate", locationWithRectValue(0, Double.NaN)),
                Arguments.of("infinite coordinate", locationWithRectValue(1, Double.POSITIVE_INFINITY)),
                Arguments.of("rectangle length other than four", locationWith("lineRects", List.of(List.of(72.0, 700.0, 300.0)))),
                Arguments.of("reverse edges", locationWith("lineRects", List.of(List.of(300.0, 700.0, 72.0, 714.0)))),
                Arguments.of("x before page box", locationWith("lineRects", List.of(List.of(49.0, 650.0, 300.0, 664.0)))),
                Arguments.of("x beyond page box", locationWith("lineRects", List.of(List.of(72.0, 650.0, 551.0, 664.0)))),
                Arguments.of("y beyond page box", locationWith("lineRects", List.of(List.of(72.0, 650.0, 300.0, 741.0))))
        );
    }

    private static Map<String, Object> validLocation() {
        Map<String, Object> location = new HashMap<>();
        location.put("pageNo", 1);
        location.put("pageBox", List.of(50.0, 60.0, 550.0, 740.0));
        location.put("pageWidth", 500.0);
        location.put("pageHeight", 680.0);
        location.put("sourceRotation", 0);
        location.put("lineRects", List.of(
                List.of(72.0, 650.0, 300.0, 664.0),
                List.of(72.0, 632.0, 250.0, 646.0)));
        return location;
    }

    private static Map<String, Object> locationWith(String field, Object value) {
        Map<String, Object> location = validLocation();
        location.put(field, value);
        return location;
    }

    private static Map<String, Object> locationWithRectValue(int index, double value) {
        Map<String, Object> location = validLocation();
        List<Double> rect = new ArrayList<>(List.of(72.0, 650.0, 300.0, 664.0));
        rect.set(index, value);
        location.put("lineRects", List.of(rect));
        return location;
    }
}
