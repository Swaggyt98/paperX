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

import java.util.List;
import java.util.Map;

import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class PaperTagsApiTest {
    private final BCryptPasswordEncoder passwordEncoder = new BCryptPasswordEncoder();

    @Autowired MockMvc mockMvc;
    @Autowired ObjectMapper objectMapper;
    @Autowired JdbcTemplate jdbcTemplate;

    @BeforeEach
    void setUp() {
        jdbcTemplate.update("delete from paper_paragraphs");
        jdbcTemplate.update("delete from paper_parse_tasks");
        jdbcTemplate.update("delete from paper_structured_cards");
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
                3001L, 1001L, "LLM Papers", "NLP", "Owned by demo", "[\"llm\"]", "PRIVATE", "computer-science"
        );

        jdbcTemplate.update(
                """
                        insert into papers
                        (id, knowledge_base_id, owner_id, original_filename, object_key, content_type, file_size, status, page_count, created_at, tags_json)
                        values (?, ?, ?, ?, ?, ?, ?, ?, ?, current_timestamp, ?)
                        """,
                4001L, 3001L, 1001L, "alpha.pdf", "knowledge-bases/3001/papers/alpha.pdf", "application/pdf", 128L, "PARSED", 4, "[\"alpha\",\"llm\"]"
        );
        jdbcTemplate.update(
                """
                        insert into papers
                        (id, knowledge_base_id, owner_id, original_filename, object_key, content_type, file_size, status, page_count, created_at, tags_json)
                        values (?, ?, ?, ?, ?, ?, ?, ?, ?, current_timestamp, ?)
                        """,
                4002L, 3001L, 1001L, "beta.pdf", "knowledge-bases/3001/papers/beta.pdf", "application/pdf", 256L, "PARSED", 5, "[\"beta\",\"llm\"]"
        );
        jdbcTemplate.update(
                """
                        insert into papers
                        (id, knowledge_base_id, owner_id, original_filename, object_key, content_type, file_size, status, page_count, created_at, tags_json)
                        values (?, ?, ?, ?, ?, ?, ?, ?, ?, current_timestamp, ?)
                        """,
                4003L, 3001L, 1001L, "gamma.pdf", "knowledge-bases/3001/papers/gamma.pdf", "application/pdf", 64L, "PARSED", 2, "[]"
        );
    }

    @Test
    void listPapersIncludesTags() throws Exception {
        mockMvc.perform(get("/api/v1/knowledge-bases/{kbId}/papers", 3001L)
                        .header("Authorization", "Bearer " + login("demo")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.list[0].id").value(4003))
                .andExpect(jsonPath("$.list[0].tags").isArray())
                .andExpect(jsonPath("$.list[1].id").value(4002))
                .andExpect(jsonPath("$.list[1].tags[0]").value("beta"))
                .andExpect(jsonPath("$.list[1].tags[1]").value("llm"))
                .andExpect(jsonPath("$.list[2].id").value(4001))
                .andExpect(jsonPath("$.list[2].tags[0]").value("alpha"))
                .andExpect(jsonPath("$.list[2].tags[1]").value("llm"));
    }

    @Test
    void listPapersFiltersByTag() throws Exception {
        mockMvc.perform(get("/api/v1/knowledge-bases/{kbId}/papers", 3001L)
                        .param("tags", "alpha")
                        .header("Authorization", "Bearer " + login("demo")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.list[0].id").value(4001));

        mockMvc.perform(get("/api/v1/knowledge-bases/{kbId}/papers", 3001L)
                        .param("tags", "LLM")
                        .header("Authorization", "Bearer " + login("demo")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(2));
    }

    @Test
    void listTagCandidatesReturnsDistinctTagsForKnowledgeBase() throws Exception {
        mockMvc.perform(get("/api/v1/knowledge-bases/{kbId}/papers/tags", 3001L)
                        .header("Authorization", "Bearer " + login("demo")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tags", containsInAnyOrder("alpha", "beta", "llm")));
    }

    @Test
    void updateTagsReplacesAndReturnsCandidates() throws Exception {
        mockMvc.perform(patch("/api/v1/papers/{paperId}/tags", 4003L)
                        .header("Authorization", "Bearer " + login("demo"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("tags", List.of("RAG", "eval")))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paper.id").value(4003))
                .andExpect(jsonPath("$.paper.tags[0]").value("eval"))
                .andExpect(jsonPath("$.paper.tags[1]").value("rag"))
                .andExpect(jsonPath("$.candidates", containsInAnyOrder("alpha", "beta", "eval", "llm", "rag")));
    }

    @Test
    void updateTagsAcceptsEmptyListToClear() throws Exception {
        mockMvc.perform(patch("/api/v1/papers/{paperId}/tags", 4001L)
                        .header("Authorization", "Bearer " + login("demo"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("tags", List.of()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paper.tags").isArray())
                .andExpect(jsonPath("$.paper.tags").isEmpty());
    }

    @Test
    void updateTagsRejectsBlankTag() throws Exception {
        mockMvc.perform(patch("/api/v1/papers/{paperId}/tags", 4001L)
                        .header("Authorization", "Bearer " + login("demo"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("tags", List.of("  ")))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PAPER_TAGS_INVALID"));
    }

    @Test
    void updateTagsRejectsDuplicate() throws Exception {
        mockMvc.perform(patch("/api/v1/papers/{paperId}/tags", 4001L)
                        .header("Authorization", "Bearer " + login("demo"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("tags", List.of("RAG", "rag")))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PAPER_TAGS_INVALID"));
    }

    @Test
    void updateTagsRejectsTooLongTag() throws Exception {
        String tooLong = "a".repeat(41);
        mockMvc.perform(patch("/api/v1/papers/{paperId}/tags", 4001L)
                        .header("Authorization", "Bearer " + login("demo"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("tags", List.of(tooLong)))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PAPER_TAGS_INVALID"));
    }

    @Test
    void updateTagsRejectsOtherUsersPaper() throws Exception {
        jdbcTemplate.update("insert into users (id, username, password_hash, status, paid_enabled, whitelist_enabled, created_at) values (?, ?, ?, ?, ?, ?, current_timestamp)",
                1002L, "other", passwordEncoder.encode("password123"), "ENABLED", true, true);
        jdbcTemplate.update("insert into user_roles (user_id, role_id) values (?, ?)", 1002L, 2001L);

        mockMvc.perform(patch("/api/v1/papers/{paperId}/tags", 4001L)
                        .header("Authorization", "Bearer " + login("other"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("tags", List.of("evil")))))
                .andExpect(status().isForbidden());
    }

    @Test
    void updateTagsReturnsNotFoundForUnknownPaper() throws Exception {
        mockMvc.perform(patch("/api/v1/papers/{paperId}/tags", 9999L)
                        .header("Authorization", "Bearer " + login("demo"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("tags", List.of("rag")))))
                .andExpect(status().isNotFound());
    }

    @Test
    void listTagCandidatesForbidsOtherUsersKnowledgeBase() throws Exception {
        jdbcTemplate.update("insert into users (id, username, password_hash, status, paid_enabled, whitelist_enabled, created_at) values (?, ?, ?, ?, ?, ?, current_timestamp)",
                1002L, "other", passwordEncoder.encode("password123"), "ENABLED", true, true);
        jdbcTemplate.update("insert into user_roles (user_id, role_id) values (?, ?)", 1002L, 2001L);

        mockMvc.perform(get("/api/v1/knowledge-bases/{kbId}/papers/tags", 3001L)
                        .header("Authorization", "Bearer " + login("other")))
                .andExpect(status().isForbidden());
    }

    @Test
    void listPapersWithoutTagFilterReturnsAll() throws Exception {
        mockMvc.perform(get("/api/v1/knowledge-bases/{kbId}/papers", 3001L)
                        .header("Authorization", "Bearer " + login("demo")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(3));
    }

    private String login(String username) throws Exception {
        String response = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "username", username,
                                "password", "password123"
                        ))))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(response).get("accessToken").asText();
    }
}