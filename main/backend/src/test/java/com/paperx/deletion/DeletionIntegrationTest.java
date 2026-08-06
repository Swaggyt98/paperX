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
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.times;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@SpringBootTest
@ActiveProfiles("test")
class DeletionIntegrationTest {

    @Autowired DeletionService deletionService;
    @Autowired DeletionRepository repository;
    @Autowired JdbcTemplate jdbcTemplate;
    @MockBean PaperObjectStorage paperObjectStorage;
    @MockBean RabbitTemplate rabbitTemplate;

    private Long kbId;
    private String username;

    @BeforeEach
    void setUp() {
        jdbcTemplate.update("delete from deletion_checks");
        jdbcTemplate.update("delete from deletion_jobs");
        jdbcTemplate.update("delete from qa_citations");
        jdbcTemplate.update("delete from qa_messages");
        jdbcTemplate.update("delete from qa_sessions");
        jdbcTemplate.update("delete from retrieval_records");
        jdbcTemplate.update("delete from paper_structured_cards");
        jdbcTemplate.update("delete from paper_paragraphs");
        jdbcTemplate.update("delete from paper_parse_tasks");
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
        for (long pid : new long[]{4001L, 4002L, 4003L}) {
            jdbcTemplate.update(
                    """
                            insert into papers
                            (id, knowledge_base_id, owner_id, original_filename, object_key, content_type, file_size, status, page_count, created_at, tags_json)
                            values (?, ?, ?, ?, ?, ?, ?, ?, ?, current_timestamp, ?)
                            """,
                    pid, 3001L, 1001L, "p.pdf",
                    "knowledge-bases/3001/papers/test/p" + pid + ".pdf",
                    "application/pdf", 100L, "PARSED", 1, "[]");
            jdbcTemplate.update(
                    "insert into paper_paragraphs (id, paper_id, page_no, paragraph_index, text, bbox_json, created_at) values (?, ?, ?, ?, ?, null, current_timestamp)",
                    pid + 4000L, pid, 1, 0, "Text for " + pid);
            jdbcTemplate.update(
                    "insert into paper_structured_cards (paper_id, research_problem, method, results, status, updated_at) values (?, ?, ?, ?, 'PENDING', current_timestamp)",
                    pid, "P" + pid, "M" + pid, "R" + pid);
        }
        kbId = 3001L;
        username = "demo";

        when(paperObjectStorage.open(anyString())).thenReturn(new ByteArrayInputStream(new byte[]{0x25, 0x50, 0x44, 0x46}));
    }

    @Test
    void delInt001_paperDeletionCleansMysql() {
        deletionService.deletePaper(username, 4001L);
        Integer paperCount = jdbcTemplate.queryForObject("select count(*) from papers where id = ?", Integer.class, 4001L);
        assertThat(paperCount).isZero();
        Integer paraCount = jdbcTemplate.queryForObject("select count(*) from paper_paragraphs where paper_id = ?", Integer.class, 4001L);
        assertThat(paraCount).isZero();
        Integer cardCount = jdbcTemplate.queryForObject("select count(*) from paper_structured_cards where paper_id = ?", Integer.class, 4001L);
        assertThat(cardCount).isZero();
    }

    @Test
    void delInt002_paperDeletionCleansMinio() {
        deletionService.deletePaper(username, 4001L);
        verify(paperObjectStorage, times(1)).remove("knowledge-bases/3001/papers/test/p4001.pdf");
    }

    @Test
    void delInt003_paperDeletionPublishesMilvusJob() {
        deletionService.deletePaper(username, 4001L);
        verify(rabbitTemplate, atLeastOnce()).convertAndSend(anyString(), anyString(), any(PaperDeleteTaskMessage.class));
    }

    @Test
    void delInt004_graphCleanupMarksDeletedAsNoOp() {
        DeletionJob job = deletionService.deletePaper(username, 4001L);
        DeletionCheck graphCheck = repository.findChecksByJobId(job.id()).stream()
                .filter(c -> DeletionComponent.GRAPH.name().equals(c.component()))
                .findFirst().orElseThrow();
        assertThat(graphCheck.deleted()).isTrue();
    }

    @Test
    void delInt005_kbDeletionCascadesAllPapers() {
        DeletionJob job = deletionService.deleteKnowledgeBase(username, kbId);
        // All 3 papers gone
        Integer paperCount = jdbcTemplate.queryForObject("select count(*) from papers where knowledge_base_id = ?", Integer.class, kbId);
        assertThat(paperCount).isZero();
        // KB gone
        Integer kbCount = jdbcTemplate.queryForObject("select count(*) from knowledge_bases where id = ?", Integer.class, kbId);
        assertThat(kbCount).isZero();
        // DeletionChecks include 4 components per paper (3 papers * 4 = 12)
        List<DeletionCheck> checks = repository.findChecksByJobId(job.id());
        assertThat(checks.size()).isGreaterThanOrEqualTo(12);
    }

    @Test
    void delUnit001_deleteIsIdempotent() {
        DeletionJob first = deletionService.deletePaper(username, 4001L);
        DeletionJob second = deletionService.deletePaper(username, 4001L);
        assertThat(second.id()).isEqualTo(first.id());
    }
}