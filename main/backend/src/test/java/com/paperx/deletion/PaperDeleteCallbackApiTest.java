package com.paperx.deletion;

import com.paperx.paper.PaperObjectStorage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class PaperDeleteCallbackApiTest {

    @Autowired MockMvc mockMvc;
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
        jdbcTemplate.update("delete from users");
        jdbcTemplate.update(
                "insert into users (id, username, password_hash, status, paid_enabled, whitelist_enabled, created_at) values (?, ?, ?, ?, ?, ?, current_timestamp)",
                1001L, "demo", "hash", "ENABLED", true, true);
    }

    @Test
    void callbackCompletesOnlyTheExactJobPaperCheckAndIsIdempotent() throws Exception {
        DeletionJob job = repository.createJob("KNOWLEDGE_BASE", 3001L, 1001L);
        DeletionCheck first = repository.recordCheck(job.id(), DeletionComponent.MILVUS, "paper:4001");
        DeletionCheck second = repository.recordCheck(job.id(), DeletionComponent.MILVUS, "paper:4002");

        callback(job.id(), 4002L);
        callback(job.id(), 4002L);

        assertThat(repository.findCheckById(first.id()).deleted()).isFalse();
        assertThat(repository.findCheckById(second.id()).deleted()).isTrue();
        assertThat(repository.findJobById(job.id()).orElseThrow().status()).isEqualTo("RUNNING");

        callback(job.id(), 4001L);

        assertThat(repository.findCheckById(first.id()).deleted()).isTrue();
        assertThat(repository.findJobById(job.id()).orElseThrow().status()).isEqualTo("COMPLETED");
    }

    private void callback(Long jobId, Long paperId) throws Exception {
        mockMvc.perform(delete("/api/v1/internal/papers/{paperId}/milvus-delete", paperId)
                        .queryParam("jobId", jobId.toString())
                        .header("X-PaperX-Internal-Token", "test-internal-token"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paperId").value(paperId))
                .andExpect(jsonPath("$.jobId").value(jobId));
    }
}
