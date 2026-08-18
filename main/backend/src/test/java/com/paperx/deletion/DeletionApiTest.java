package com.paperx.deletion;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import com.paperx.paper.PaperObjectStorage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class DeletionApiTest {

    @Autowired MockMvc mockMvc;
    @Autowired ObjectMapper objectMapper;
    @Autowired JdbcTemplate jdbcTemplate;
    @Autowired DeletionRepository repository;
    @MockBean PaperObjectStorage paperObjectStorage;
    @MockBean RabbitTemplate rabbitTemplate;

    @BeforeEach
    void setUp() {
        jdbcTemplate.update("delete from deletion_checks");
        jdbcTemplate.update("delete from deletion_jobs");
        jdbcTemplate.update("delete from retrieval_records");
        jdbcTemplate.update("delete from qa_citations");
        jdbcTemplate.update("delete from qa_messages");
        jdbcTemplate.update("delete from qa_sessions");
        jdbcTemplate.update("delete from paper_structured_cards");
        jdbcTemplate.update("delete from paper_paragraphs");
        jdbcTemplate.update("delete from paper_parse_tasks");
        jdbcTemplate.update("delete from graph_edges");
        jdbcTemplate.update("delete from graph_nodes");
        jdbcTemplate.update("delete from papers");
        jdbcTemplate.update("delete from knowledge_bases");
        jdbcTemplate.update("delete from user_roles");
        jdbcTemplate.update("delete from login_sessions");
        jdbcTemplate.update("delete from users where id in (1001, 1002)");
        jdbcTemplate.update(
                "insert into users (id, username, password_hash, status, paid_enabled, whitelist_enabled, created_at) values (?, ?, ?, ?, ?, ?, current_timestamp)",
                1001L, "demo", "hash", "ENABLED", true, true);
        jdbcTemplate.update(
                "insert into users (id, username, password_hash, status, paid_enabled, whitelist_enabled, created_at) values (?, ?, ?, ?, ?, ?, current_timestamp)",
                1002L, "other", "hash", "ENABLED", true, true);
        jdbcTemplate.update("delete from users");
        jdbcTemplate.update("insert into users (id, username, password_hash, status, paid_enabled, whitelist_enabled, created_at) values (?, ?, ?, ?, ?, ?, current_timestamp)", 1001L, "demo", "hash", "ENABLED", true, true);
    }

    @Test
    @WithMockUser(username = "demo")
    void getReturnsJobWithChecks() throws Exception {
        DeletionJob job = repository.createJob("PAPER", 9001L, 1001L);
        DeletionCheck check = repository.recordCheck(job.id(), DeletionComponent.MYSQL, "paper:9001");
        repository.markCheckDeleted(check.id(), null);

        mockMvc.perform(get("/api/v1/deletion-jobs/{jobId}", job.id()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(job.id()))
                .andExpect(jsonPath("$.targetType").value("PAPER"))
                .andExpect(jsonPath("$.targetId").value(9001))
                .andExpect(jsonPath("$.status").value("RUNNING"))
                .andExpect(jsonPath("$.checks.length()").value(1))
                .andExpect(jsonPath("$.checks[0].component").value("MYSQL"))
                .andExpect(jsonPath("$.checks[0].deleted").value(true));
    }

    @Test
    @WithMockUser(username = "demo")
    void getReturns404ForMissingJob() throws Exception {
        mockMvc.perform(get("/api/v1/deletion-jobs/{jobId}", 99999L))
                .andExpect(status().isNotFound());
    }

    @Test
    @WithMockUser(username = "demo")
    void jobContainsAllFourComponents() throws Exception {
        DeletionJob job = repository.createJob("PAPER", 9002L, 1001L);
        for (DeletionComponent c : DeletionComponent.values()) {
            repository.recordCheck(job.id(), c, c.name().toLowerCase() + ":9002");
        }

        mockMvc.perform(get("/api/v1/deletion-jobs/{jobId}", job.id()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.checks.length()").value(4));
    }

    @Test
    @WithMockUser(username = "other")
    void getRejectsJobOwnedByAnotherUser() throws Exception {
        DeletionJob job = repository.createJob("PAPER", 9001L, 1001L);

        mockMvc.perform(get("/api/v1/deletion-jobs/{jobId}", job.id()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("DELETION_FORBIDDEN"));
    }
}
