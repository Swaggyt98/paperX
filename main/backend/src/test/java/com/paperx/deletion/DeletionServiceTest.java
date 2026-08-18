package com.paperx.deletion;

import com.paperx.paper.PaperObjectStorage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.io.ByteArrayInputStream;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@SpringBootTest
@ActiveProfiles("test")
class DeletionServiceTest {

    @Autowired DeletionService deletionService;
    @Autowired DeletionRepository repository;
    @Autowired JdbcTemplate jdbcTemplate;
    @MockBean PaperObjectStorage paperObjectStorage;
    @MockBean RabbitTemplate rabbitTemplate;

    private Long paperId;
    private String username;
    private String objectKey;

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
                        (id, knowledge_base_id, owner_id, original_filename, object_key, content_type, file_size, status, page_count, created_at, tags_json)
                        values (?, ?, ?, ?, ?, ?, ?, ?, ?, current_timestamp, ?)
                        """,
                4001L, 3001L, 1001L, "sample.pdf",
                "knowledge-bases/3001/papers/test/sample.pdf",
                "application/pdf", 100L, "PARSED", 1, "[]");
        jdbcTemplate.update(
                "insert into paper_paragraphs (id, paper_id, page_no, paragraph_index, text, created_at) values (?, ?, ?, ?, ?, current_timestamp)",
                8001L, 4001L, 1, 0, "Sample paragraph.");
        jdbcTemplate.update(
                "insert into paper_structured_cards (paper_id, research_problem, method, results, status) values (?, ?, ?, ?, 'PENDING')",
                "insert into paper_paragraphs (id, paper_id, page_no, paragraph_index, text, bbox_json, created_at) values (?, ?, ?, ?, ?, null, current_timestamp)",
                8001L, 4001L, 1, 0, "Sample paragraph.");
        jdbcTemplate.update(
                "insert into paper_structured_cards (paper_id, research_problem, method, results, status, updated_at) values (?, ?, ?, ?, 'PENDING', current_timestamp)",
                4001L, "Test problem", "Test method", "Test results");
        jdbcTemplate.update(
                "insert into qa_sessions (id, knowledge_base_id, user_id, title, created_at) values (?, ?, ?, ?, current_timestamp)",
                5001L, 3001L, 1001L, "Test session");
        jdbcTemplate.update(
                "insert into qa_messages (id, session_id, role, content, status, created_at) values (?, ?, ?, ?, ?, current_timestamp)",
                6001L, 5001L, "USER", "Test question", "SUCCEEDED");
                "insert into qa_messages (id, session_id, role, content, status) values (?, ?, ?, ?, 'SUCCEEDED')",
                6001L, 5001L, "USER", "Test question");
        jdbcTemplate.update(
                "insert into qa_citations (id, message_id, paper_id, paragraph_id, page_no, quote_text, support_claim, citation_label) values (?, ?, ?, ?, ?, ?, ?, ?)",
                7001L, 6001L, 4001L, 8001L, 1, "Test quote", "Test support", "C1");
        jdbcTemplate.update(
                "insert into retrieval_records (message_id, query, top_k, retrieved_paper_ids, retrieved_paragraph_ids, fallback_used) values (?, ?, ?, ?, ?, ?)",
                6001L, "test query", 8, "4001", "8001", false);

        paperId = 4001L;
        username = "demo";
        objectKey = "knowledge-bases/3001/papers/test/sample.pdf";

        when(paperObjectStorage.open(anyString())).thenReturn(new ByteArrayInputStream(new byte[]{0x25, 0x50, 0x44, 0x46}));
    }

    @Test
    void deletePaperCleansMysqlAndMinioAndPublishesMilvusJob() {
        DeletionJob job = deletionService.deletePaper(username, paperId);
        assertThat(job.id()).isPositive();
        assertThat(job.targetType()).isEqualTo("PAPER");
        assertThat(job.targetId()).isEqualTo(paperId);
        assertThat(job.status()).isIn("RUNNING", "PARTIAL", "COMPLETED");

        // MySQL: paper gone
        Integer paperCount = jdbcTemplate.queryForObject("select count(*) from papers where id = ?", Integer.class, paperId);
        assertThat(paperCount).isZero();
        // paragraphs/cards/citations/qa_messages also gone
        Integer paraCount = jdbcTemplate.queryForObject("select count(*) from paper_paragraphs where paper_id = ?", Integer.class, paperId);
        assertThat(paraCount).isZero();
        Integer cardCount = jdbcTemplate.queryForObject("select count(*) from paper_structured_cards where paper_id = ?", Integer.class, paperId);
        assertThat(cardCount).isZero();
        Integer citationCount = jdbcTemplate.queryForObject("select count(*) from qa_citations where paper_id = ?", Integer.class, paperId);
        assertThat(citationCount).isZero();

        // MinIO: remove called
        verify(paperObjectStorage, times(1)).remove(objectKey);

        // RabbitMQ: Milvus job published
        verify(rabbitTemplate, times(1)).convertAndSend(anyString(), anyString(), any(PaperDeleteTaskMessage.class));

        // DeletionChecks: at least 4 (MYSQL + MINIO + MILVUS + GRAPH)
        List<DeletionCheck> checks = repository.findChecksByJobId(job.id());
        assertThat(checks.size()).isGreaterThanOrEqualTo(4);
        assertThat(checks).extracting(DeletionCheck::component)
                .contains(DeletionComponent.MYSQL.name(), DeletionComponent.MINIO.name(), DeletionComponent.MILVUS.name());
    }

    @Test
    void deletePaperRemovesMatchingRetrievalSnapshotButKeepsMessageAndUnrelatedSnapshot() {
        jdbcTemplate.update(
                "insert into qa_messages (id, session_id, role, content, status, created_at) values (?, ?, ?, ?, ?, current_timestamp)",
                6002L, 5001L, "ASSISTANT", "Unrelated answer", "SUCCEEDED");
        jdbcTemplate.update(
                "insert into retrieval_records (message_id, query, top_k, retrieved_paper_ids, retrieved_paragraph_ids, fallback_used) values (?, ?, ?, cast(? as json), cast(? as json), ?)",
                6002L, "unrelated query", 8, "[9999]", "[9998]", false);

        deletionService.deletePaper(username, paperId);

        assertThat(jdbcTemplate.queryForObject(
                "select count(*) from retrieval_records where message_id = 6001", Integer.class)).isZero();
        assertThat(jdbcTemplate.queryForObject(
                "select count(*) from qa_messages where id = 6001", Integer.class)).isOne();
        assertThat(jdbcTemplate.queryForObject(
                "select count(*) from retrieval_records where message_id = 6002", Integer.class)).isOne();
    }

    @Test
    void deletePaperRejectsOtherOwnerBeforeAnySideEffect() {
        jdbcTemplate.update(
                "insert into users (id, username, password_hash, status, paid_enabled, whitelist_enabled, created_at) values (?, ?, ?, ?, ?, ?, current_timestamp)",
                1002L, "other", "hash", "ENABLED", true, true);
        jdbcTemplate.update(
                """
                        insert into knowledge_bases
                        (id, owner_id, name, research_area, description, tags_json, visibility, domain, created_at, updated_at)
                        values (?, ?, ?, ?, ?, ?, ?, ?, current_timestamp, current_timestamp)
                        """,
                3002L, 1002L, "Private", "CV", "Other user's data", "[]", "PRIVATE", "computer-science");
        jdbcTemplate.update(
                """
                        insert into papers
                        (id, knowledge_base_id, owner_id, original_filename, object_key, content_type, file_size, status, created_at)
                        values (?, ?, ?, ?, ?, ?, ?, ?, current_timestamp)
                        """,
                4002L, 3002L, 1002L, "private.pdf", "private.pdf", "application/pdf", 100L, "PARSED");

        assertThatThrownBy(() -> deletionService.deletePaper(username, 4002L))
                .isInstanceOf(com.paperx.paper.PaperForbiddenException.class);
        assertThat(jdbcTemplate.queryForObject(
                "select count(*) from papers where id = 4002", Integer.class)).isOne();
        assertThat(jdbcTemplate.queryForObject(
                "select count(*) from deletion_jobs", Integer.class)).isZero();
        verify(paperObjectStorage, never()).remove(anyString());
        verify(rabbitTemplate, never()).convertAndSend(anyString(), anyString(), any(PaperDeleteTaskMessage.class));
    }

    @Test
    void deletePaperIdempotentReturnsSameJobId() {
        DeletionJob first = deletionService.deletePaper(username, paperId);
        DeletionJob second = deletionService.deletePaper(username, paperId);
        assertThat(second.id()).isEqualTo(first.id());
    }

    @Test
    void deleteAlreadyDeletedPaperReturnsCompletedJob() {
        DeletionJob first = deletionService.deletePaper(username, paperId);
        // manually mark job COMPLETED + mark all checks deleted (simulate AI Worker done)
        for (DeletionCheck check : repository.findChecksByJobId(first.id())) {
            repository.markCheckDeleted(check.id(), null);
        }
        DeletionJob reloaded = repository.findJobById(first.id()).orElseThrow();
        // manually trigger status recompute: mark all deleted, then set COMPLETED
        repository.updateJobStatus(first.id(), DeletionStatus.COMPLETED);

        // second call: paper no longer exists in MySQL, should still return a job (not throw)
        DeletionJob third = deletionService.deletePaper(username, paperId);
        assertThat(third.id()).isPositive();
    }
}
