package com.paperx.paper;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.charset.StandardCharsets;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * USER-API-003 / USER-INT-001 (LOCALA912321-5): enforce that paper upload is
 * gated by {@code whitelist_enabled} or the ROOT role, and that the gate
 * re-reads the database on every request so a whitelist flip takes effect
 * without re-issuing the JWT.
 *
 * <p>Lives in its own class so its setUp does not collide with the admin
 * whitelist tests in {@code AdminApiTest} or with the duplicate-detection
 * tests in {@code PaperDuplicateApiTest} / {@code PaperApiTest}.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class PaperPermissionApiTest {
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

    private static final long PAID_USER_ID = 1001L;
    private static final long FREE_USER_ID = 1002L;
    private static final long ROOT_USER_ID = 1003L;
    private static final long FREE_KB_ID = 3001L;
    private static final long PAID_KB_ID = 3002L;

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

        jdbcTemplate.update("insert into roles (id, code, name) values (2001, 'USER', 'User')");
        jdbcTemplate.update("insert into roles (id, code, name) values (2002, 'ROOT', 'Root')");

        // Paid, whitelisted user - 斤拷 control case for USER-API-003.
        jdbcTemplate.update(
                "insert into users (id, username, password_hash, status, paid_enabled, whitelist_enabled, created_at) values (?, ?, ?, ?, ?, ?, current_timestamp)",
                PAID_USER_ID,
                "alice",
                passwordEncoder.encode("password123"),
                "ENABLED",
                true,
                true
        );
        jdbcTemplate.update("insert into user_roles (user_id, role_id) values (?, ?)", PAID_USER_ID, 2001L);

        // Free, non-whitelisted user - 斤拷 target case for USER-API-003.
        jdbcTemplate.update(
                "insert into users (id, username, password_hash, status, paid_enabled, whitelist_enabled, created_at) values (?, ?, ?, ?, ?, ?, current_timestamp)",
                FREE_USER_ID,
                "bob",
                passwordEncoder.encode("password123"),
                "ENABLED",
                false,
                false
        );
        jdbcTemplate.update("insert into user_roles (user_id, role_id) values (?, ?)", FREE_USER_ID, 2001L);

        // ROOT user - 斤拷 proves the role bypass still works.
        jdbcTemplate.update(
                "insert into users (id, username, password_hash, status, paid_enabled, whitelist_enabled, created_at) values (?, ?, ?, ?, ?, ?, current_timestamp)",
                ROOT_USER_ID,
                "root",
                passwordEncoder.encode("password123"),
                "ENABLED",
                false,
                false
        );
        jdbcTemplate.update("insert into user_roles (user_id, role_id) values (?, ?)", ROOT_USER_ID, 2002L);

        jdbcTemplate.update(
                """
                        insert into knowledge_bases
                        (id, owner_id, name, research_area, description, tags_json, visibility, domain, created_at, updated_at)
                        values (?, ?, ?, ?, ?, ?, ?, ?, current_timestamp, current_timestamp)
                        """,
                PAID_KB_ID,
                PAID_USER_ID,
                "Alice KB",
                "NLP",
                "Owned by alice",
                "[\"nlp\"]",
                "PRIVATE",
                "computer-science"
        );
        jdbcTemplate.update(
                """
                        insert into knowledge_bases
                        (id, owner_id, name, research_area, description, tags_json, visibility, domain, created_at, updated_at)
                        values (?, ?, ?, ?, ?, ?, ?, ?, current_timestamp, current_timestamp)
                        """,
                FREE_KB_ID,
                FREE_USER_ID,
                "Bob KB",
                "NLP",
                "Owned by bob",
                "[\"nlp\"]",
                "PRIVATE",
                "computer-science"
        );
    }

    @Test
    void nonWhitelistedUserUploadReturns403PaperPermissionDenied() throws Exception {
        // USER-API-003: a regular non-whitelisted user uploading a PDF must be
        // rejected with 403 + PAPER_PERMISSION_DENIED, and must not create a
        // paper row or a parse task.
        MockMultipartFile file = new MockMultipartFile(
                "file",
                "blocked.pdf",
                "application/pdf",
                "%PDF-1.7\nblocked".getBytes(StandardCharsets.UTF_8)
        );

        mockMvc.perform(multipart("/api/v1/knowledge-bases/{kbId}/papers", FREE_KB_ID)
                        .file(file)
                        .param("copyrightConfirmed", "true")
                        .header("Authorization", "Bearer " + login("bob")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("PAPER_PERMISSION_DENIED"));

        Integer paperCount = jdbcTemplate.queryForObject("select count(*) from papers", Integer.class);
        Integer taskCount = jdbcTemplate.queryForObject("select count(*) from paper_parse_tasks", Integer.class);
        assertThat(paperCount).isEqualTo(0);
        assertThat(taskCount).isEqualTo(0);
    }

    @Test
    void whitelistedUserUploadStillSucceeds() throws Exception {
        // Control case: a whitelisted user uploads successfully. Ensures that
        // the rejection above is genuinely permission-gated, not a generic
        // 403 from a misconfigured SecurityFilterChain.
        MockMultipartFile file = new MockMultipartFile(
                "file",
                "ok.pdf",
                "application/pdf",
                "%PDF-1.7\nok".getBytes(StandardCharsets.UTF_8)
        );

        mockMvc.perform(multipart("/api/v1/knowledge-bases/{kbId}/papers", PAID_KB_ID)
                        .file(file)
                        .param("copyrightConfirmed", "true")
                        .header("Authorization", "Bearer " + login("alice")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paperId").isNumber())
                .andExpect(jsonPath("$.status").value("PROCESSING"));
    }

    @Test
    void rootRoleBypassesWhitelistCheck() throws Exception {
        // The ROOT bypass must work even when whitelist_enabled is false.
        MockMultipartFile file = new MockMultipartFile(
                "file",
                "root.pdf",
                "application/pdf",
                "%PDF-1.7\nroot".getBytes(StandardCharsets.UTF_8)
        );

        // root has no KB of their own; the check runs before KB lookup, so
        // the rejection should be the KB-level forbidden, not the upload
        // permission denied. To exercise the upload permission path itself
        // we put root in front of their own KB.
        jdbcTemplate.update(
                """
                        insert into knowledge_bases
                        (id, owner_id, name, research_area, description, tags_json, visibility, domain, created_at, updated_at)
                        values (?, ?, ?, ?, ?, ?, ?, ?, current_timestamp, current_timestamp)
                        """,
                3003L,
                ROOT_USER_ID,
                "Root KB",
                "NLP",
                "Owned by root",
                "[\"nlp\"]",
                "PRIVATE",
                "computer-science"
        );

        mockMvc.perform(multipart("/api/v1/knowledge-bases/{kbId}/papers", 3003L)
                        .file(file)
                        .param("copyrightConfirmed", "true")
                        .header("Authorization", "Bearer " + login("root")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paperId").isNumber())
                .andExpect(jsonPath("$.status").value("PROCESSING"));
    }

    @Test
    void whitelistRevocationTakesEffectWithoutReLogin() throws Exception {
        // USER-INT-001: alice is whitelisted at login time, gets a JWT, then
        // an admin flips whitelist_enabled to false. The next upload with the
        // SAME access token must be rejected - 斤拷 proving JwtService does not
        // cache permissions and PaperService re-reads the user row on every
        // request.
        String aliceToken = login("alice");

        // sanity: whitelisted state allows upload first.
        MockMultipartFile first = new MockMultipartFile(
                "file",
                "first.pdf",
                "application/pdf",
                "%PDF-1.7\nfirst".getBytes(StandardCharsets.UTF_8)
        );
        mockMvc.perform(multipart("/api/v1/knowledge-bases/{kbId}/papers", PAID_KB_ID)
                        .file(first)
                        .param("copyrightConfirmed", "true")
                        .header("Authorization", "Bearer " + aliceToken))
                .andExpect(status().isOk());

        // simulate admin revoking the whitelist; do NOT touch the token.
        jdbcTemplate.update(
                "update users set whitelist_enabled = false where id = ?",
                PAID_USER_ID
        );

        MockMultipartFile second = new MockMultipartFile(
                "file",
                "second.pdf",
                "application/pdf",
                "%PDF-1.7\nsecond".getBytes(StandardCharsets.UTF_8)
        );
        mockMvc.perform(multipart("/api/v1/knowledge-bases/{kbId}/papers", PAID_KB_ID)
                        .file(second)
                        .param("copyrightConfirmed", "true")
                        .header("Authorization", "Bearer " + aliceToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("PAPER_PERMISSION_DENIED"));

        // The first upload must have created exactly one paper; the second
        // (rejected) must NOT create a second paper row.
        Integer paperCount = jdbcTemplate.queryForObject("select count(*) from papers", Integer.class);
        assertThat(paperCount).isEqualTo(1);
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
