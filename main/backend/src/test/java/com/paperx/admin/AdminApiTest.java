package com.paperx.admin;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AdminApiTest {
    private final BCryptPasswordEncoder passwordEncoder = new BCryptPasswordEncoder();

    @Autowired
    MockMvc mockMvc;

    @Autowired
    ObjectMapper objectMapper;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @MockBean
    com.paperx.paper.PaperObjectStorage paperObjectStorage;

    @MockBean
    RabbitTemplate rabbitTemplate;

    @BeforeEach
    void setUp() {
        jdbcTemplate.update("delete from qa_citations");
        jdbcTemplate.update("delete from retrieval_records");
        jdbcTemplate.update("delete from qa_messages");
        jdbcTemplate.update("delete from qa_sessions");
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
        jdbcTemplate.update("delete from users where username <> 'system'");

        jdbcTemplate.update("insert into roles (id, code, name) values (2001, 'USER', 'User')");
        jdbcTemplate.update("insert into roles (id, code, name) values (2002, 'ROOT', 'Root')");

        jdbcTemplate.update(
                "insert into users (id, username, password_hash, status, paid_enabled, whitelist_enabled, created_at) values (?, ?, ?, ?, ?, ?, current_timestamp)",
                1001L,
                "demo",
                passwordEncoder.encode("password123"),
                "ENABLED",
                true,
                true
        );
        jdbcTemplate.update("insert into user_roles (user_id, role_id) values (?, ?)", 1001L, 2002L);

        jdbcTemplate.update(
                "insert into users (id, username, password_hash, status, paid_enabled, whitelist_enabled, created_at) values (?, ?, ?, ?, ?, ?, current_timestamp)",
                1002L,
                "other",
                passwordEncoder.encode("password123"),
                "ENABLED",
                false,
                false
        );
        jdbcTemplate.update("insert into user_roles (user_id, role_id) values (?, ?)", 1002L, 2001L);
    }

    @Test
    void listUsersRequiresRoot() throws Exception {
        String token = login("other");
        mockMvc.perform(get("/api/v1/admin/users")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden());
    }

    @Test
    void listUsersReturnsPaginatedRootUser() throws Exception {
        String token = login("demo");
        MvcResult result = mockMvc.perform(get("/api/v1/admin/users")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.list[0].username").value("demo"))
                .andExpect(jsonPath("$.list[0].roles[0]").value("ROOT"))
                .andExpect(jsonPath("$.list[0].whitelistEnabled").value(true))
                .andReturn();
        JsonNode body = objectMapper.readTree(result.getResponse().getContentAsString());
        assertThat(body.get("list").size()).isGreaterThanOrEqualTo(2);
        assertThat(body.get("total").asInt()).isGreaterThanOrEqualTo(2);
    }

    @Test
    void listUsersSupportsFilterAndPagination() throws Exception {
        String token = login("demo");
        mockMvc.perform(get("/api/v1/admin/users")
                        .param("username", "demo")
                        .param("status", "ENABLED")
                        .param("page", "0")
                        .param("size", "10")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.list[0].username").value("demo"))
                .andExpect(jsonPath("$.total").value(1));
    }

    @Test
    void updateRolesReplacesRoleAssignments() throws Exception {
        String token = login("demo");
        mockMvc.perform(patch("/api/v1/admin/users/{id}/roles", 1002L)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("roles", List.of("USER", "ROOT"))))
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(1002))
                .andExpect(jsonPath("$.roles[0]").value("ROOT"))
                .andExpect(jsonPath("$.roles[1]").value("USER"));

        Integer rootCount = jdbcTemplate.queryForObject(
                "select count(*) from user_roles ur join roles r on r.id = ur.role_id where ur.user_id = 1002 and r.code = 'ROOT'",
                Integer.class
        );
        assertThat(rootCount).isEqualTo(1);
    }

    @Test
    void updateRolesRejectsUnknownRole() throws Exception {
        String token = login("demo");
        mockMvc.perform(patch("/api/v1/admin/users/{id}/roles", 1002L)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("roles", List.of("ADMIN"))))
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("ADMIN_ROLE_INVALID"));
    }

    @Test
    void updateWhitelistEnablesUser() throws Exception {
        String token = login("demo");
        mockMvc.perform(patch("/api/v1/admin/users/{id}/whitelist", 1002L)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("enabled", true, "reason", "approved")))
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(1002))
                .andExpect(jsonPath("$.whitelistEnabled").value(true))
                .andExpect(jsonPath("$.whitelistReason").value("approved"));

        Boolean enabled = jdbcTemplate.queryForObject(
                "select whitelist_enabled from users where id = 1002",
                Boolean.class
        );
        assertThat(enabled).isTrue();
    }

    @Test
    void updateWhitelistDisablesUser() throws Exception {
        String token = login("demo");
        mockMvc.perform(patch("/api/v1/admin/users/{id}/whitelist", 1002L)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("enabled", false, "reason", "revoked")))
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.whitelistEnabled").value(false));

        Boolean enabled = jdbcTemplate.queryForObject(
                "select whitelist_enabled from users where id = 1002",
                Boolean.class
        );
        assertThat(enabled).isFalse();
    }

    @Test
    void usageAggregatesCountersAcrossDateRange() throws Exception {
        jdbcTemplate.update(
                """
                        insert into knowledge_bases
                        (id, owner_id, name, research_area, description, tags_json, visibility, domain, is_builtin, created_at, updated_at)
                        values (?, ?, ?, ?, ?, ?, ?, ?, false, current_timestamp, current_timestamp)
                        """,
                3001L,
                1002L,
                "Papers",
                "NLP",
                "",
                "[]",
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
                1002L,
                "x.pdf",
                "x.pdf",
                "application/pdf",
                10L,
                "PARSED"
        );
        jdbcTemplate.update(
                "insert into paper_parse_tasks (paper_id, status, started_at, finished_at) values (?, 'SUCCEEDED', current_timestamp, current_timestamp)",
                4001L
        );
        jdbcTemplate.update(
                "insert into paper_parse_tasks (paper_id, status, started_at, finished_at, error_code, error_message) values (?, 'FAILED', current_timestamp, current_timestamp, 'PAPER_PARSE_TIMEOUT', 'timed out')",
                4001L
        );
        jdbcTemplate.update(
                "insert into qa_sessions (knowledge_base_id, user_id, title) values (?, ?, 'session')",
                3001L,
                1002L
        );
        Long sessionId = jdbcTemplate.queryForObject("select id from qa_sessions where knowledge_base_id = ? and user_id = ?", Long.class, 3001L, 1002L);
        jdbcTemplate.update(
                "insert into qa_messages (session_id, role, content, status) values (?, 'USER', 'hi', 'ANSWERED')",
                sessionId
        );

        String token = login("demo");
        mockMvc.perform(get("/api/v1/admin/usage")
                        .param("from", "2000-01-01")
                        .param("to", "2099-12-31")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.uploadCount").value(1))
                .andExpect(jsonPath("$.parseCount").value(2))
                .andExpect(jsonPath("$.qaCount").value(1));
    }

    @Test
    void usageRejectsInvalidDateRange() throws Exception {
        String token = login("demo");
        mockMvc.perform(get("/api/v1/admin/usage")
                        .param("from", "not-a-date")
                        .param("to", "2099-12-31")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isBadRequest());
    }

    @Test
    void parseFailuresListReturnsFailedTasks() throws Exception {
        jdbcTemplate.update(
                """
                        insert into knowledge_bases
                        (id, owner_id, name, research_area, description, tags_json, visibility, domain, is_builtin, created_at, updated_at)
                        values (?, ?, ?, ?, ?, ?, ?, ?, false, current_timestamp, current_timestamp)
                        """,
                3001L,
                1002L,
                "Papers",
                "NLP",
                "",
                "[]",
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
                1002L,
                "x.pdf",
                "x.pdf",
                "application/pdf",
                10L,
                "FAILED"
        );
        jdbcTemplate.update(
                "insert into paper_parse_tasks (paper_id, status, error_code, error_message, started_at, finished_at) values (?, 'FAILED', 'PAPER_PARSE_TIMEOUT', 'timed out', current_timestamp, current_timestamp)",
                4001L
        );

        String token = login("demo");
        mockMvc.perform(get("/api/v1/admin/parse-failures")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.list[0].paperId").value(4001))
                .andExpect(jsonPath("$.list[0].errorCode").value("PAPER_PARSE_TIMEOUT"))
                .andExpect(jsonPath("$.list[0].ownerUsername").value("other"));
    }

    @Test
    void createBuiltinKnowledgeBaseReturnsFlag() throws Exception {
        String token = login("demo");
        mockMvc.perform(post("/api/v1/admin/builtin-knowledge-bases")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", "Builtin CS",
                                "researchArea", "Computer Science",
                                "description", "Default CS knowledge base",
                                "tags", List.of("cs", "default"),
                                "domain", "computer-science"
                        )))
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.isBuiltin").value(true))
                .andExpect(jsonPath("$.name").value("Builtin CS"));

        Integer builtinCount = jdbcTemplate.queryForObject(
                "select count(*) from knowledge_bases where is_builtin = true",
                Integer.class
        );
        assertThat(builtinCount).isEqualTo(1);
    }

    @Test
    void createBuiltinKnowledgeBaseRejectsMissingName() throws Exception {
        String token = login("demo");
        mockMvc.perform(post("/api/v1/admin/builtin-knowledge-bases")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", "",
                                "researchArea", "",
                                "description", "",
                                "tags", List.of(),
                                "domain", "computer-science"
                        )))
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isBadRequest());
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
