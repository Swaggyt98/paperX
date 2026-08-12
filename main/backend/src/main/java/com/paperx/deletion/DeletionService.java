package com.paperx.deletion;

import com.paperx.paper.PaperObjectStorage;
import com.paperx.paper.PaperRepository;
import com.paperx.paper.PaperRepository.FileAccess;
import com.paperx.paper.PaperForbiddenException;
import com.paperx.graph.GraphRepository;
import com.paperx.user.UserAccount;
import com.paperx.user.UserAccountRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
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
    private final GraphRepository graphRepository;

    @Autowired
    public DeletionService(DeletionRepository repository,
                           DeletionPublisher publisher,
                           PaperObjectStorage paperObjectStorage,
                           PaperRepository paperRepository,
                           UserAccountRepository userAccountRepository,
                           JdbcTemplate jdbcTemplate,
                           GraphRepository graphRepository) {
        this.repository = repository;
        this.publisher = publisher;
        this.paperObjectStorage = paperObjectStorage;
        this.paperRepository = paperRepository;
        this.userAccountRepository = userAccountRepository;
        this.jdbcTemplate = jdbcTemplate;
        this.graphRepository = graphRepository;
    }

    public DeletionJob deletePaper(String username, Long paperId) {
        return deletePapers(username, List.of(paperId)).getFirst();
    }

    public List<DeletionJob> deletePapers(String username, List<Long> paperIds) {
        UserAccount user = requireUser(username);
        List<Long> uniqueIds = new ArrayList<>(new LinkedHashSet<>(paperIds));
        Map<Long, FileAccess> existing = new LinkedHashMap<>();
        for (FileAccess paper : paperRepository.findFileAccessByIds(uniqueIds)) {
            existing.put(paper.paperId(), paper);
        }
        if (existing.values().stream().anyMatch(paper -> !paper.ownerId().equals(user.id()))) {
            throw new PaperForbiddenException();
        }
        List<DeletionJob> jobs = new ArrayList<>();
        for (Long paperId : uniqueIds) {
            jobs.add(deleteAuthorizedPaper(user, paperId, existing.get(paperId)));
        }
        return jobs;
    }

    private DeletionJob deleteAuthorizedPaper(UserAccount user, Long paperId, FileAccess paper) {
        Optional<DeletionJob> anyJob = repository.findLatestJobByTargetAndRequestedBy("PAPER", paperId, user.id());
        if (anyJob.isPresent()) {
            return anyJob.get();
        }
        if (paper == null) {
            return createSyntheticCompletedJob("PAPER", paperId, user.id());
        }
        DeletionJob job = repository.createJob("PAPER", paperId, user.id());
        recordChecksForPaper(job.id(), paperId, paper.objectKey());

        boolean failed = runSyncCleanup(job.id(), paper);
        publisher.publishPaperDelete(paperId, job.id());

        return finalizeJob(job.id(), failed);
    }

    public DeletionJob deleteKnowledgeBase(String username, Long kbId) {
        UserAccount user = requireUser(username);

        Optional<DeletionJob> anyJob = repository.findLatestJobByTargetAndRequestedBy(
                "KNOWLEDGE_BASE", kbId, user.id());
        if (anyJob.isPresent()) {
            return anyJob.get();
        }
        List<Long> paperIds = jdbcTemplate.query(
                "select id from papers where knowledge_base_id = ? and owner_id = ?",
                (rs, rowNum) -> rs.getLong("id"),
                kbId, user.id());

        DeletionJob job = repository.createJob("KNOWLEDGE_BASE", kbId, user.id());
        boolean failed = false;

        Map<Long, FileAccess> papersById = new LinkedHashMap<>();
        for (FileAccess paper : paperRepository.findFileAccessByIds(paperIds)) {
            papersById.put(paper.paperId(), paper);
        }
        for (Long paperId : paperIds) {
            try {
                FileAccess paper = papersById.get(paperId);
                recordChecksForPaper(job.id(), paperId, paper.objectKey());
                failed |= runSyncCleanup(job.id(), paper);
                publisher.publishPaperDelete(paperId, job.id());
            } catch (Exception e) {
                log.error("Failed to enqueue paper {} during kb {} deletion: {}", paperId, kbId, e.getMessage());
                failed = true;
            }
        }

        DeletionCheck kbGraphCheck = repository.recordCheck(
                job.id(), DeletionComponent.GRAPH, "knowledge-base:" + kbId);
        try {
            graphRepository.deleteByKbId(kbId);
            repository.markCheckDeleted(kbGraphCheck.id(), null);
        } catch (Exception e) {
            log.error("Failed to delete graph for kb {}: {}", kbId, e.getMessage());
            repository.markCheckDeleted(kbGraphCheck.id(), e.getMessage());
            failed = true;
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

    public DeletionJob findOwnedJob(String username, Long jobId) {
        UserAccount user = requireUser(username);
        DeletionJob job = repository.findJobById(jobId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Deletion job not found."));
        if (!job.requestedBy().equals(user.id())) {
            throw new DeletionForbiddenException();
        }
        return job;
    }

    private UserAccount requireUser(String username) {
        return userAccountRepository.findByUsername(username)
                .orElseThrow(() -> new UsernameNotFoundException(username));
    }

    public void markMilvusDeleted(Long jobId, Long paperId) {
        if (repository.findJobById(jobId).isEmpty()) {
            log.warn("No deletion job {} for paper {}", jobId, paperId);
            return;
        }
        Optional<DeletionCheck> check = repository.findCheck(
                jobId, DeletionComponent.MILVUS, "paper:" + paperId);
        if (check.isEmpty()) {
            log.warn("No Milvus deletion check in job {} for paper {}", jobId, paperId);
            return;
        }
        repository.markCheckDeleted(check.get().id(), null);
        if (allChecksDeleted(jobId)) {
            repository.updateJobStatus(jobId, DeletionStatus.COMPLETED);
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

    private boolean runSyncCleanup(Long jobId, FileAccess paper) {
        boolean failed = false;
        failed |= cleanupGraph(jobId, paper);
        failed |= cleanupMysql(jobId, paper.paperId());
        failed |= cleanupMinio(jobId, paper.objectKey());
        return failed;
    }

    private boolean cleanupMysql(Long jobId, Long paperId) {
        DeletionCheck check = requireCheck(jobId, DeletionComponent.MYSQL, "paper:" + paperId);
        try {
            jdbcTemplate.update(
                    "delete from retrieval_records where json_contains(retrieved_paper_ids, cast(? as json))",
                    paperId.toString());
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
        DeletionCheck check = requireCheck(jobId, DeletionComponent.MINIO, "object:" + objectKey);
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

    private boolean cleanupGraph(Long jobId, FileAccess paper) {
        DeletionCheck check = requireCheck(
                jobId, DeletionComponent.GRAPH, "paper:" + paper.paperId());
        try {
            graphRepository.deleteByPaperId(paper.paperId());
            graphRepository.deleteOrphansByKbId(paper.knowledgeBaseId());
            repository.markCheckDeleted(check.id(), null);
            return false;
        } catch (Exception e) {
            log.error("Graph cleanup failed for paper {}: {}", paper.paperId(), e.getMessage());
            repository.markCheckDeleted(check.id(), e.getMessage());
            return true;
        }
    }

    private DeletionCheck requireCheck(
            Long jobId, DeletionComponent component, String targetKey) {
        return repository.findCheck(jobId, component, targetKey)
                .orElseThrow(() -> new IllegalStateException(
                        "Deletion check not found: " + component + " " + targetKey));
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
