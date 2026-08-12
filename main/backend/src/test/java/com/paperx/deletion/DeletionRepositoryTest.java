package com.paperx.deletion;

import com.paperx.user.UserAccount;
import com.paperx.user.UserAccountRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
class DeletionRepositoryTest {

    @Autowired JdbcTemplate jdbcTemplate;
    @Autowired DeletionRepository repository;
    @Autowired UserAccountRepository userAccountRepository;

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

        userAccountRepository.findByUsername("demo").orElseGet(() -> null);
        if (userAccountRepository.findByUsername("demo").isEmpty()) {
            jdbcTemplate.update(
                "insert into users (id, username, password_hash, status, paid_enabled, whitelist_enabled, created_at) values (?, ?, ?, ?, ?, ?, current_timestamp)",
                1001L, "demo", "hash", "ENABLED", true, true);
        }
    }

    @Test
    void createsJobAndChecksAndUpdatesStatus() {
        DeletionJob job = repository.createJob("PAPER", 9001L, 1001L);
        assertThat(job.id()).isPositive();
        assertThat(job.targetType()).isEqualTo("PAPER");
        assertThat(job.targetId()).isEqualTo(9001L);
        assertThat(job.requestedBy()).isEqualTo(1001L);
        assertThat(job.status()).isEqualTo("RUNNING");
        assertThat(job.startedAt()).isNotNull();
        assertThat(job.finishedAt()).isNull();

        DeletionCheck mysqlCheck = repository.recordCheck(job.id(), DeletionComponent.MYSQL, "paper:9001");
        assertThat(mysqlCheck.id()).isPositive();
        assertThat(mysqlCheck.jobId()).isEqualTo(job.id());
        assertThat(mysqlCheck.component()).isEqualTo("MYSQL");
        assertThat(mysqlCheck.targetKey()).isEqualTo("paper:9001");
        assertThat(mysqlCheck.deleted()).isFalse();
        assertThat(mysqlCheck.checkedAt()).isNull();

        DeletionCheck minioCheck = repository.recordCheck(job.id(), DeletionComponent.MINIO, "object:knowledge-bases/1/papers/x.pdf");
        assertThat(minioCheck.id()).isPositive();

        List<DeletionCheck> checks = repository.findChecksByJobId(job.id());
        assertThat(checks).hasSize(2);
        assertThat(checks).extracting(DeletionCheck::component).containsExactlyInAnyOrder("MYSQL", "MINIO");

        repository.markCheckDeleted(mysqlCheck.id(), null);
        DeletionCheck reloaded = repository.findCheckById(mysqlCheck.id());
        assertThat(reloaded.deleted()).isTrue();
        assertThat(reloaded.checkedAt()).isNotNull();
        assertThat(reloaded.errorMessage()).isNull();

        repository.updateJobStatus(job.id(), DeletionStatus.COMPLETED);
        DeletionJob reloadedJob = repository.findJobById(job.id()).orElseThrow();
        assertThat(reloadedJob.status()).isEqualTo("COMPLETED");
        assertThat(reloadedJob.finishedAt()).isNotNull();
    }

    @Test
    void findActiveJobByTargetReturnsNullWhenNone() {
        assertThat(repository.findActiveJobByTarget("PAPER", 9999L)).isEmpty();
    }

    @Test
    void latestJobLookupIsScopedToRequester() {
        DeletionJob job = repository.createJob("PAPER", 9001L, 1001L);

        assertThat(repository.findLatestJobByTargetAndRequestedBy("PAPER", 9001L, 1001L))
                .contains(job);
        assertThat(repository.findLatestJobByTargetAndRequestedBy("PAPER", 9001L, 1002L))
                .isEmpty();
    }

    @Test
    void checkLookupMatchesComponentAndTarget() {
        DeletionJob job = repository.createJob("KNOWLEDGE_BASE", 3001L, 1001L);
        DeletionCheck first = repository.recordCheck(job.id(), DeletionComponent.GRAPH, "paper:4001");
        DeletionCheck second = repository.recordCheck(job.id(), DeletionComponent.GRAPH, "paper:4002");

        assertThat(repository.findCheck(job.id(), DeletionComponent.GRAPH, "paper:4002"))
                .contains(second);
        assertThat(second.id()).isNotEqualTo(first.id());
    }
}
