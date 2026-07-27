package com.paperx.deletion;

import com.paperx.paper.PaperObjectStorage;
import com.paperx.paper.PaperRepository;
import com.paperx.paper.PaperRepository.FileAccess;
import com.paperx.user.UserAccount;
import com.paperx.user.UserAccountRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Optional;

@Service
public class DeletionService {

    private static final Logger log = LoggerFactory.getLogger(DeletionService.class);

    private final DeletionRepository repository;
    private final DeletionPublisher publisher;
    private final PaperObjectStorage paperObjectStorage;
    private final PaperRepository paperRepository;
    private final UserAccountRepository userAccountRepository;
    private final JdbcTemplate jdbcTemplate;

    @Autowired
    public DeletionService(DeletionRepository repository,
                           DeletionPublisher publisher,
                           PaperObjectStorage paperObjectStorage,
                           PaperRepository paperRepository,
                           UserAccountRepository userAccountRepository,
                           JdbcTemplate jdbcTemplate) {
        this.repository = repository;
        this.publisher = publisher;
        this.paperObjectStorage = paperObjectStorage;
        this.paperRepository = paperRepository;
        this.userAccountRepository = userAccountRepository;
        this.jdbcTemplate = jdbcTemplate;
    }

    public DeletionJob deletePaper(String username, Long paperId) {
        UserAccount user = userAccountRepository.findByUsername(username)
                .orElseThrow(() -> new UsernameNotFoundException(username));

        Optional<DeletionJob> anyJob = repository.findLatestJobByTarget("PAPER", paperId);
        if (anyJob.isPresent()) {
            return anyJob.get();
        }

        Optional<FileAccess> paperOpt = paperRepository.findFileAccessById(paperId);
        if (paperOpt.isEmpty()) {
            return createSyntheticCompletedJob("PAPER", paperId, user.id());
        }

        FileAccess paper = paperOpt.get();
        DeletionJob job = repository.createJob("PAPER", paperId, user.id());
        recordChecksForPaper(job.id(), paperId, paper.objectKey());

        boolean failed = runSyncCleanup(job.id(), paperId, paper.objectKey());
        publisher.publishPaperDelete(paperId, job.id());

        return finalizeJob(job.id(), failed);
    }

    public DeletionJob deleteKnowledgeBase(String username, Long kbId) {
        UserAccount user = userAccountRepository.findByUsername(username)
                .orElseThrow(() -> new UsernameNotFoundException(username));

        Optional<DeletionJob> anyJob = repository.findLatestJobByTarget("KNOWLEDGE_BASE", kbId);
        if (anyJob.isPresent()) {
            return anyJob.get();
        }
        Optional<DeletionJob> active = repository.findActiveJobByTarget("KNOWLEDGE_BASE", kbId);
        if (active.isPresent()) {
            return active.get();
        }

        List<Long> paperIds = jdbcTemplate.query(
                "select id from papers where knowledge_base_id = ? and owner_id = ?",
                (rs, rowNum) -> rs.getLong("id"),
                kbId, user.id());

        DeletionJob job = repository.createJob("KNOWLEDGE_BASE", kbId, user.id());
        boolean failed = false;

        for (Long paperId : paperIds) {
            try {
                String objectKey = jdbcTemplate.queryForObject(
                        "select object_key from papers where id = ?", String.class, paperId);
                recordChecksForPaper(job.id(), paperId, objectKey);
                failed |= runSyncCleanup(job.id(), paperId, objectKey);
                publisher.publishPaperDelete(paperId, job.id());
            } catch (Exception e) {
                log.error("Failed to enqueue paper {} during kb {} deletion: {}", paperId, kbId, e.getMessage());
                failed = true;
            }
        }

        try {
            jdbcTemplate.update("delete from qa_sessions where knowledge_base_id = ?", kbId);
            jdbcTemplate.update("delete from knowledge_bases where id = ? and owner_id = ?", kbId, user.id());
        } catch (Exception e) {
            log.error("Failed to delete kb {} row: {}", kbId, e.getMessage());
            failed = true;
        }

        return finalizeJob(job.id(), failed);
    }

    public void markMilvusDeleted(Long paperId) {
        Optional<DeletionJob> jobOpt = repository.findActiveJobByTarget("PAPER", paperId);
        if (jobOpt.isEmpty()) {
            log.warn("No active deletion job for paper {}", paperId);
            return;
        }
        DeletionJob job = jobOpt.get();
        for (DeletionCheck check : repository.findChecksByJobId(job.id())) {
            if (DeletionComponent.MILVUS.name().equals(check.component())) {
                repository.markCheckDeleted(check.id(), null);
                break;
            }
        }
        if (allChecksDeleted(job.id())) {
            repository.updateJobStatus(job.id(), DeletionStatus.COMPLETED);
        }
    }

    private DeletionJob createSyntheticCompletedJob(String targetType, Long targetId, Long userId) {
        DeletionJob job = repository.createJob(targetType, targetId, userId);
        DeletionCheck check = repository.recordCheck(job.id(), DeletionComponent.MYSQL, targetType.toLowerCase() + ":" + targetId);
        repository.markCheckDeleted(check.id(), null);
        repository.updateJobStatus(job.id(), DeletionStatus.COMPLETED);
        return repository.findJobById(job.id()).orElseThrow();
    }

    private void recordChecksForPaper(Long jobId, Long paperId, String objectKey) {
        repository.recordCheck(jobId, DeletionComponent.MYSQL, "paper:" + paperId);
        repository.recordCheck(jobId, DeletionComponent.MINIO, "object:" + objectKey);
        repository.recordCheck(jobId, DeletionComponent.MILVUS, "paper:" + paperId);
        repository.recordCheck(jobId, DeletionComponent.GRAPH, "paper:" + paperId);
    }

    private boolean runSyncCleanup(Long jobId, Long paperId, String objectKey) {
        boolean failed = false;
        failed |= cleanupMysql(jobId, paperId);
        failed |= cleanupMinio(jobId, objectKey);
        failed |= cleanupGraph(jobId, paperId);
        return failed;
    }

    private boolean cleanupMysql(Long jobId, Long paperId) {
        DeletionCheck check = findCheckByComponent(jobId, DeletionComponent.MYSQL);
        try {
            jdbcTemplate.update("delete from qa_citations where paper_id = ?", paperId);
                       jdbcTemplate.update("delete from paper_structured_cards where paper_id = ?", paperId);
            jdbcTemplate.update("delete from paper_paragraphs where paper_id = ?", paperId);
            jdbcTemplate.update("delete from paper_parse_tasks where paper_id = ?", paperId);
            jdbcTemplate.update("delete from papers where id = ?", paperId);
            repository.markCheckDeleted(check.id(), null);
            return false;
        } catch (Exception e) {
            log.error("MySQL cleanup failed for paper {}: {}", paperId, e.getMessage());
            repository.markCheckDeleted(check.id(), e.getMessage());
            return true;
        }
    }

    private boolean cleanupMinio(Long jobId, String objectKey) {
        DeletionCheck check = findCheckByComponent(jobId, DeletionComponent.MINIO);
        try {
            paperObjectStorage.remove(objectKey);
            repository.markCheckDeleted(check.id(), null);
            return false;
        } catch (Exception e) {
            log.error("MinIO cleanup failed for {}: {}", objectKey, e.getMessage());
            repository.markCheckDeleted(check.id(), e.getMessage());
            return true;
        }
    }

    private boolean cleanupGraph(Long jobId, Long paperId) {
        DeletionCheck check = findCheckByComponent(jobId, DeletionComponent.GRAPH);
        // Graph tables (graph_nodes / graph_edges) do not exist yet; treat as no-op placeholder.
        repository.markCheckDeleted(check.id(), null);
        return false;
    }

    private DeletionCheck findCheckByComponent(Long jobId, DeletionComponent component) {
        for (DeletionCheck c : repository.findChecksByJobId(jobId)) {
            if (component.name().equals(c.component())) {
                return c;
            }
        }
        throw new IllegalStateException("Deletion check for component " + component + " not found in job " + jobId);
    }

    private boolean allChecksDeleted(Long jobId) {
        for (DeletionCheck c : repository.findChecksByJobId(jobId)) {
            if (!c.deleted()) return false;
        }
        return true;
    }

    private DeletionJob finalizeJob(Long jobId, boolean failed) {
        if (allChecksDeleted(jobId)) {
            repository.updateJobStatus(jobId, DeletionStatus.COMPLETED);
        } else if (failed) {
            repository.updateJobStatus(jobId, DeletionStatus.PARTIAL);
        }
        return repository.findJobById(jobId).orElseThrow();
    }
}
