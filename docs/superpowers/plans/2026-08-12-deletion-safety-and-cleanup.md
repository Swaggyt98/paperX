# Deletion Safety and Cleanup Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Close cross-user deletion paths and make paper/knowledge-base deletion physically clean retrieval snapshots, graph data, and correctly correlated deletion checks.

**Architecture:** Keep the existing modular-monolith deletion orchestrator. Add one preflight authorization boundary before side effects, delegate physical graph operations to `GraphRepository`, use exact deletion-check keys, and carry the existing RabbitMQ `jobId` through the AI callback. Preserve QA message history while deleting whole retrieval snapshots that reference a removed paper.

**Tech Stack:** Java 21, Spring Boot, Spring Security, JdbcTemplate, MySQL JSON, RabbitMQ, Python, pytest, JUnit 5, MockMvc, Mockito.

## Global Constraints

- Follow `docs/TDD/科研助手AI-Agent-TDD测试驱动文档-v1.0.md`, especially `DEL-INT-001..005`, `DEL-API-001`, and `DEL-UNIT-001`.
- Backend remains a modular monolith under `main/backend/src/main/java/com/paperx/`.
- Do not add a migration, dependency, top-level module, or external service.
- Preserve `POST /api/v1/papers/batch-delete` success response fields.
- Preserve QA sessions/messages; delete an entire retrieval snapshot when it references a deleted paper.
- Run every production change through a witnessed RED → GREEN cycle.
- Do not stage or modify the unrelated untracked frontend layout files and test-result directories already present in the workspace.

---

## File Map

- Create `main/backend/src/main/java/com/paperx/paper/PaperForbiddenException.java`: stable paper ownership failure.
- Create `main/backend/src/main/java/com/paperx/deletion/DeletionForbiddenException.java`: stable deletion-job ownership failure.
- Modify `main/backend/src/main/java/com/paperx/common/GlobalExceptionHandler.java`: map both failures to API errors.
- Modify `main/backend/src/main/java/com/paperx/paper/PaperRepository.java`: expose deletion metadata for one or many paper IDs.
- Modify `main/backend/src/main/java/com/paperx/paper/PaperService.java`: delegate batch authorization and deletion to one service call.
- Modify `main/backend/src/main/java/com/paperx/deletion/DeletionRepository.java`: owner-scoped job lookup and exact check lookup.
- Modify `main/backend/src/main/java/com/paperx/deletion/DeletionService.java`: preflight, cleanup orchestration, exact checks, and callback correlation.
- Modify `main/backend/src/main/java/com/paperx/deletion/DeletionController.java`: enforce job ownership.
- Modify `main/backend/src/main/java/com/paperx/deletion/PaperDeleteCallbackController.java`: accept `jobId`.
- Modify `main/backend/src/main/java/com/paperx/graph/GraphRepository.java`: paper, orphan, and knowledge-base physical deletion.
- Modify `main/ai-service/app/core/backend_client.py`: send `jobId` in callback.
- Modify `main/ai-service/app/deletion/worker.py`: forward message `job_id`.
- Modify deletion and paper test classes; create one Backend callback test and one AI worker test.
- Modify `AGENTS.md`: record completion only after all verification passes.

---

### Task 1: Make deletion authorization atomic and owner-scoped

**Files:**
- Create: `main/backend/src/main/java/com/paperx/paper/PaperForbiddenException.java`
- Create: `main/backend/src/main/java/com/paperx/deletion/DeletionForbiddenException.java`
- Modify: `main/backend/src/main/java/com/paperx/common/GlobalExceptionHandler.java`
- Modify: `main/backend/src/main/java/com/paperx/paper/PaperRepository.java`
- Modify: `main/backend/src/main/java/com/paperx/paper/PaperService.java`
- Modify: `main/backend/src/main/java/com/paperx/deletion/DeletionRepository.java`
- Modify: `main/backend/src/main/java/com/paperx/deletion/DeletionService.java`
- Modify: `main/backend/src/main/java/com/paperx/deletion/DeletionController.java`
- Test: `main/backend/src/test/java/com/paperx/deletion/DeletionServiceTest.java`
- Test: `main/backend/src/test/java/com/paperx/deletion/DeletionRepositoryTest.java`
- Test: `main/backend/src/test/java/com/paperx/deletion/DeletionApiTest.java`
- Test: `main/backend/src/test/java/com/paperx/paper/PaperApiTest.java`

**Interfaces:**
- Produces: `List<DeletionJob> DeletionService.deletePapers(String username, List<Long> paperIds)`.
- Produces: `DeletionJob DeletionService.findOwnedJob(String username, Long jobId)`.
- Produces: `Optional<DeletionJob> DeletionRepository.findLatestJobByTargetAndRequestedBy(String targetType, Long targetId, Long requestedBy)`.
- Produces: `List<PaperRepository.FileAccess> PaperRepository.findFileAccessByIds(List<Long> paperIds)`.
- Changes: `FileAccess` includes `knowledgeBaseId` for later graph cleanup.

- [ ] **Step 1: Add failing service and API authorization tests**

Add a second user, knowledge base, and paper in the relevant fixtures. Add these assertions (using each test class's existing helpers and mocks):

```java
@Test
void deletePaperRejectsOtherOwnerBeforeAnySideEffect() {
    assertThatThrownBy(() -> deletionService.deletePaper("demo", 4002L))
            .isInstanceOf(PaperForbiddenException.class);
    assertThat(jdbcTemplate.queryForObject(
            "select count(*) from papers where id = 4002", Integer.class)).isOne();
    assertThat(jdbcTemplate.queryForObject(
            "select count(*) from deletion_jobs", Integer.class)).isZero();
    verify(paperObjectStorage, never()).remove(anyString());
    verify(rabbitTemplate, never()).convertAndSend(anyString(), anyString(), any());
}
```

```java
@Test
void batchDeleteRejectsMixedOwnershipWithoutDeletingOwnedPaper() throws Exception {
    mockMvc.perform(post("/api/v1/papers/batch-delete")
                    .header("Authorization", "Bearer " + login("demo"))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"paperIds\":[4001,4002]}"))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code").value("PAPER_FORBIDDEN"));

    assertThat(jdbcTemplate.queryForObject(
            "select count(*) from papers where id in (4001,4002)", Integer.class)).isEqualTo(2);
    assertThat(jdbcTemplate.queryForObject(
            "select count(*) from deletion_jobs", Integer.class)).isZero();
}
```

Add an owner-scoped repository test:

```java
@Test
void latestJobLookupIsScopedToRequester() {
    DeletionJob job = repository.createJob("PAPER", 9001L, 1001L);
    assertThat(repository.findLatestJobByTargetAndRequestedBy("PAPER", 9001L, 1001L))
            .contains(job);
    assertThat(repository.findLatestJobByTargetAndRequestedBy("PAPER", 9001L, 1002L))
            .isEmpty();
}
```

Add a deletion-job API test with users `demo` and `other`:

```java
@Test
@WithMockUser(username = "other")
void getRejectsJobOwnedByAnotherUser() throws Exception {
    DeletionJob job = repository.createJob("PAPER", 9001L, 1001L);
    mockMvc.perform(get("/api/v1/deletion-jobs/{jobId}", job.id()))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code").value("DELETION_FORBIDDEN"));
}
```

- [ ] **Step 2: Run the focused Backend tests and witness RED**

Run from `main/backend`:

```powershell
mvn "-Dtest=DeletionServiceTest,DeletionRepositoryTest,DeletionApiTest,PaperApiTest" test
```

Expected: failures because the exceptions, owner-scoped repository method, batch preflight, and job ownership check do not exist.

- [ ] **Step 3: Add stable authorization exceptions and mappings**

Create:

```java
package com.paperx.paper;

public class PaperForbiddenException extends RuntimeException {
}
```

```java
package com.paperx.deletion;

public class DeletionForbiddenException extends RuntimeException {
}
```

Add handlers:

```java
@ExceptionHandler(PaperForbiddenException.class)
ResponseEntity<ApiError> handlePaperForbidden() {
    return ResponseEntity.status(HttpStatus.FORBIDDEN)
            .body(new ApiError("PAPER_FORBIDDEN", "Paper does not belong to the current user."));
}

@ExceptionHandler(DeletionForbiddenException.class)
ResponseEntity<ApiError> handleDeletionForbidden() {
    return ResponseEntity.status(HttpStatus.FORBIDDEN)
            .body(new ApiError("DELETION_FORBIDDEN", "Deletion job does not belong to the current user."));
}
```

- [ ] **Step 4: Add deletion metadata and owner-scoped repository queries**

Change the paper metadata query to select `knowledge_base_id` and map:

```java
public record FileAccess(
        Long paperId,
        Long knowledgeBaseId,
        Long ownerId,
        String originalFilename,
        String objectKey,
        String contentType,
        Long fileSize
) {}
```

Implement the batch lookup with bound placeholders:

```java
public List<FileAccess> findFileAccessByIds(List<Long> paperIds) {
    if (paperIds.isEmpty()) return List.of();
    String placeholders = String.join(",", Collections.nCopies(paperIds.size(), "?"));
    return jdbcTemplate.query(
            "select id, knowledge_base_id, owner_id, original_filename, object_key, content_type, file_size " +
                    "from papers where id in (" + placeholders + ")",
            (rs, rowNum) -> mapFileAccess(rs),
            paperIds.toArray());
}
```

Make `findFileAccessById` use the same mapper. In `DeletionRepository`, add:

```java
public Optional<DeletionJob> findLatestJobByTargetAndRequestedBy(
        String targetType, Long targetId, Long requestedBy) {
    return jdbcTemplate.query(
            "select id, target_type, target_id, status, requested_by, started_at, finished_at " +
                    "from deletion_jobs where target_type = ? and target_id = ? and requested_by = ? " +
                    "order by id desc limit 1",
            this::mapJob,
            targetType, targetId, requestedBy).stream().findFirst();
}
```

Extract the existing row-to-record lambda to `mapJob(ResultSet rs, int rowNum)` so all job queries share the same mapping.

- [ ] **Step 5: Implement preflight before deletion side effects**

In `DeletionService`, make single deletion delegate to a batch method:

```java
public DeletionJob deletePaper(String username, Long paperId) {
    return deletePapers(username, List.of(paperId)).getFirst();
}

public List<DeletionJob> deletePapers(String username, List<Long> paperIds) {
    UserAccount user = requireUser(username);
    List<Long> uniqueIds = new ArrayList<>(new LinkedHashSet<>(paperIds));
    Map<Long, FileAccess> existing = paperRepository.findFileAccessByIds(uniqueIds).stream()
            .collect(Collectors.toMap(FileAccess::paperId, Function.identity()));

    if (existing.values().stream().anyMatch(paper -> !paper.ownerId().equals(user.id()))) {
        throw new PaperForbiddenException();
    }

    List<DeletionJob> jobs = new ArrayList<>();
    for (Long paperId : uniqueIds) {
        jobs.add(deleteAuthorizedTarget(user, paperId, existing.get(paperId)));
    }
    return jobs;
}
```

`deleteAuthorizedTarget` must first use `findLatestJobByTargetAndRequestedBy`; only then create an idempotent synthetic job for a missing row or execute cleanup for an owned `FileAccess`.

Change `PaperService.batchDelete` to:

```java
public Map<String, Object> batchDelete(List<Long> paperIds, String username) {
    List<Long> jobIds = deletionService.deletePapers(username, paperIds).stream()
            .map(DeletionJob::id)
            .toList();
    return Map.of("deletionJobIds", jobIds, "deleted", jobIds.size());
}
```

Add `DeletionService.findOwnedJob` and use it from `DeletionController`:

```java
public DeletionJob findOwnedJob(String username, Long jobId) {
    UserAccount user = requireUser(username);
    DeletionJob job = repository.findJobById(jobId)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Deletion job not found."));
    if (!job.requestedBy().equals(user.id())) throw new DeletionForbiddenException();
    return job;
}
```

- [ ] **Step 6: Run focused tests and witness GREEN**

Run:

```powershell
mvn "-Dtest=DeletionServiceTest,DeletionRepositoryTest,DeletionApiTest,PaperApiTest" test
```

Expected: all selected tests pass; the mixed batch leaves both papers and creates zero deletion jobs.

- [ ] **Step 7: Commit Task 1**

```powershell
git add main/backend/src/main/java/com/paperx/common/GlobalExceptionHandler.java main/backend/src/main/java/com/paperx/paper main/backend/src/main/java/com/paperx/deletion main/backend/src/test/java/com/paperx/paper/PaperApiTest.java main/backend/src/test/java/com/paperx/deletion
git commit -m "fix: enforce deletion ownership"
```

Before committing, verify `git diff --cached --name-only` contains no frontend test-result path.

---

### Task 2: Physically clean retrieval snapshots and graph data

**Files:**
- Modify: `main/backend/src/main/java/com/paperx/graph/GraphRepository.java`
- Modify: `main/backend/src/main/java/com/paperx/deletion/DeletionRepository.java`
- Modify: `main/backend/src/main/java/com/paperx/deletion/DeletionService.java`
- Test: `main/backend/src/test/java/com/paperx/deletion/DeletionRepositoryTest.java`
- Test: `main/backend/src/test/java/com/paperx/deletion/DeletionServiceTest.java`
- Test: `main/backend/src/test/java/com/paperx/deletion/DeletionIntegrationTest.java`

**Interfaces:**
- Consumes: `FileAccess.knowledgeBaseId()` from Task 1.
- Produces: `int GraphRepository.deleteByPaperId(Long paperId)` (existing, now used).
- Produces: `int GraphRepository.deleteOrphansByKbId(Long kbId)`.
- Produces: `void GraphRepository.deleteByKbId(Long kbId)`.
- Produces: `Optional<DeletionCheck> DeletionRepository.findCheck(Long jobId, DeletionComponent component, String targetKey)`.

- [ ] **Step 1: Replace the graph no-op and retrieval omission tests with real failing fixtures**

Fix test cleanup order to delete `graph_edges` before `graph_nodes`, and `retrieval_records` before `qa_messages`. Add retrieval assertions:

```java
@Test
void deletePaperRemovesMatchingRetrievalSnapshotButKeepsMessageAndUnrelatedSnapshot() {
    deletionService.deletePaper(username, 4001L);

    assertThat(jdbcTemplate.queryForObject(
            "select count(*) from retrieval_records where message_id = 6001", Integer.class)).isZero();
    assertThat(jdbcTemplate.queryForObject(
            "select count(*) from qa_messages where id = 6001", Integer.class)).isOne();
    assertThat(jdbcTemplate.queryForObject(
            "select count(*) from retrieval_records where message_id = 6002", Integer.class)).isOne();
}
```

Replace `delInt004_graphCleanupMarksDeletedAsNoOp` with a fixture containing two paper nodes, a shared entity node, one orphan-after-delete node, and edges. Assert:

```java
deletionService.deletePaper(username, 4001L);

assertThat(count("select count(*) from graph_nodes where paper_id = 4001")).isZero();
assertThat(count("select count(*) from graph_edges where source_id = 9101 or target_id = 9101")).isZero();
assertThat(count("select count(*) from graph_nodes where id = 9201")).isZero();
assertThat(count("select count(*) from graph_nodes where id = 9202")).isOne();
```

Extend `DEL-INT-005` with a standalone entity node under the knowledge base and assert both graph tables are empty after knowledge-base deletion.

Add exact-check repository coverage:

```java
@Test
void checkLookupMatchesComponentAndTarget() {
    DeletionJob job = repository.createJob("KNOWLEDGE_BASE", 3001L, 1001L);
    DeletionCheck first = repository.recordCheck(job.id(), DeletionComponent.GRAPH, "paper:4001");
    DeletionCheck second = repository.recordCheck(job.id(), DeletionComponent.GRAPH, "paper:4002");
    assertThat(repository.findCheck(job.id(), DeletionComponent.GRAPH, "paper:4002"))
            .contains(second)
            .doesNotContain(first);
}
```

- [ ] **Step 2: Run integration tests and witness RED**

Run from `main/backend`:

```powershell
mvn "-Dtest=DeletionServiceTest,DeletionIntegrationTest,DeletionRepositoryTest" test
```

Expected: retrieval record remains; the old graph no-op leaves entity nodes or the knowledge-base foreign key blocks deletion; exact check lookup is missing.

- [ ] **Step 3: Add exact check lookup and graph delete operations**

Extract the current check mapping in `DeletionRepository` to `mapCheck` and add:

```java
public Optional<DeletionCheck> findCheck(
        Long jobId, DeletionComponent component, String targetKey) {
    return jdbcTemplate.query(
            "select id, job_id, component, target_key, deleted, checked_at, error_message " +
                    "from deletion_checks where job_id = ? and component = ? and target_key = ?",
            this::mapCheck,
            jobId, component.name(), targetKey).stream().findFirst();
}
```

Replace `findCheckByComponent` in `DeletionService` with:

```java
private DeletionCheck requireCheck(
        Long jobId, DeletionComponent component, String targetKey) {
    return repository.findCheck(jobId, component, targetKey)
            .orElseThrow(() -> new IllegalStateException(
                    "Deletion check not found: " + component + " " + targetKey));
}
```

MYSQL and GRAPH use `paper:{paperId}`; MINIO uses `object:{objectKey}`. Keep the existing `deleteByPaperId` and add:

```java
@Transactional
public int deleteOrphansByKbId(Long kbId) {
    return jdbcTemplate.update("""
            delete n from graph_nodes n
            left join graph_edges outgoing on outgoing.source_id = n.id
            left join graph_edges incoming on incoming.target_id = n.id
            where n.kb_id = ? and n.paper_id is null
              and outgoing.id is null and incoming.id is null
            """, kbId);
}

@Transactional
public void deleteByKbId(Long kbId) {
    jdbcTemplate.update("delete from graph_edges where kb_id = ?", kbId);
    jdbcTemplate.update("delete from graph_nodes where kb_id = ?", kbId);
}
```

- [ ] **Step 4: Implement graph and retrieval cleanup in deletion orchestration**

Inject `GraphRepository`. Run graph cleanup before deleting the paper row:

```java
private boolean cleanupGraph(Long jobId, FileAccess paper) {
    DeletionCheck check = requireCheck(jobId, DeletionComponent.GRAPH, "paper:" + paper.paperId());
    try {
        graphRepository.deleteByPaperId(paper.paperId());
        graphRepository.deleteOrphansByKbId(paper.knowledgeBaseId());
        repository.markCheckDeleted(check.id(), null);
        return false;
    } catch (Exception e) {
        repository.markCheckDeleted(check.id(), e.getMessage());
        return true;
    }
}
```

At the start of MySQL cleanup, use exact MySQL JSON membership:

```java
jdbcTemplate.update(
        "delete from retrieval_records where json_contains(retrieved_paper_ids, cast(? as json))",
        paperId.toString());
```

Then retain the existing explicit citation/card/paragraph/task/paper deletes. Do not delete `qa_messages` or `qa_sessions` for a paper deletion.

For the knowledge-base final cleanup, call `graphRepository.deleteByKbId(kbId)` before deleting `qa_sessions` and `knowledge_bases`.

- [ ] **Step 5: Run focused tests and witness GREEN**

Run:

```powershell
mvn "-Dtest=DeletionServiceTest,DeletionIntegrationTest,DeletionRepositoryTest,GraphRepositoryTest,GraphServiceTest,GraphTopicClusterTest,GraphMethodTaskDatasetTest" test
```

Expected: all selected tests pass, including real `DEL-INT-004` and extended `DEL-INT-005`.

- [ ] **Step 6: Commit Task 2**

```powershell
git add main/backend/src/main/java/com/paperx/graph/GraphRepository.java main/backend/src/main/java/com/paperx/deletion/DeletionRepository.java main/backend/src/main/java/com/paperx/deletion/DeletionService.java main/backend/src/test/java/com/paperx/deletion
git commit -m "fix: clean graph and retrieval deletion data"
```

---

### Task 3: Correlate every deletion check and Milvus callback

**Files:**
- Modify: `main/backend/src/main/java/com/paperx/deletion/DeletionRepository.java`
- Modify: `main/backend/src/main/java/com/paperx/deletion/DeletionService.java`
- Modify: `main/backend/src/main/java/com/paperx/deletion/PaperDeleteCallbackController.java`
- Create: `main/backend/src/test/java/com/paperx/deletion/PaperDeleteCallbackApiTest.java`
- Modify: `main/backend/src/test/java/com/paperx/deletion/DeletionRepositoryTest.java`
- Modify: `main/backend/src/test/java/com/paperx/deletion/DeletionIntegrationTest.java`

**Interfaces:**
- Consumes: `DeletionRepository.findCheck(Long jobId, DeletionComponent component, String targetKey)` from Task 2.
- Changes: `void DeletionService.markMilvusDeleted(Long jobId, Long paperId)`.
- Changes: internal callback requires `jobId` query parameter.

- [ ] **Step 1: Add failing callback and multi-paper correlation tests**

Create `PaperDeleteCallbackApiTest` with a knowledge-base job containing two Milvus checks. Call:

```java
mockMvc.perform(delete("/api/v1/internal/papers/{paperId}/milvus-delete", 4002L)
                .queryParam("jobId", job.id().toString())
                .header("X-PaperX-Internal-Token", "test-internal-token"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.paperId").value(4002));
```

Assert only `paper:4002` is complete. Then callback `paper:4001` and assert the job becomes `COMPLETED` when all checks are complete. Call one callback twice to prove idempotency.

Extend knowledge-base integration coverage to assert every MYSQL, MINIO, GRAPH, and MILVUS check has a unique expected target key and no later paper leaves a synchronous check unfinished.

- [ ] **Step 2: Run focused tests and witness RED**

```powershell
mvn "-Dtest=DeletionRepositoryTest,DeletionIntegrationTest,PaperDeleteCallbackApiTest" test
```

Expected: old callback signature and repeated first-component Milvus check failures.

- [ ] **Step 3: Add the knowledge-base graph check and exact Milvus targets**

Use the Task 2 `requireCheck` helper for MILVUS target `paper:{paperId}`. During knowledge-base deletion, record one additional GRAPH check with target `knowledge-base:{kbId}` and mark it around the existing `graphRepository.deleteByKbId(kbId)` call:

```java
DeletionCheck kbGraph = repository.recordCheck(
        job.id(), DeletionComponent.GRAPH, "knowledge-base:" + kbId);
try {
    graphRepository.deleteByKbId(kbId);
    repository.markCheckDeleted(kbGraph.id(), null);
} catch (Exception e) {
    repository.markCheckDeleted(kbGraph.id(), e.getMessage());
    failed = true;
}
```

- [ ] **Step 4: Correlate Backend callback by job and paper**

Change service and controller:

```java
public void markMilvusDeleted(Long jobId, Long paperId) {
    Optional<DeletionJob> job = repository.findJobById(jobId);
    if (job.isEmpty()) return;
    Optional<DeletionCheck> check = repository.findCheck(
            jobId, DeletionComponent.MILVUS, "paper:" + paperId);
    if (check.isEmpty()) return;
    repository.markCheckDeleted(check.get().id(), null);
    if (allChecksDeleted(jobId)) {
        repository.updateJobStatus(jobId, DeletionStatus.COMPLETED);
    }
}
```

```java
@DeleteMapping("/{paperId}/milvus-delete")
public Map<String, Object> markMilvusDeleted(
        @PathVariable Long paperId,
        @RequestParam Long jobId) {
    deletionService.markMilvusDeleted(jobId, paperId);
    return Map.of("paperId", paperId, "jobId", jobId, "status", "marked");
}
```

- [ ] **Step 5: Run focused tests and witness GREEN**

```powershell
mvn "-Dtest=DeletionRepositoryTest,DeletionIntegrationTest,PaperDeleteCallbackApiTest" test
```

Expected: all selected tests pass; two callbacks complete two distinct checks and then the knowledge-base job.

- [ ] **Step 6: Commit Task 3**

```powershell
git add main/backend/src/main/java/com/paperx/deletion main/backend/src/test/java/com/paperx/deletion
git commit -m "fix: correlate deletion checks by target"
```

---

### Task 4: Carry deletion job ID through the AI service

**Files:**
- Modify: `main/ai-service/app/core/backend_client.py`
- Modify: `main/ai-service/app/deletion/worker.py`
- Modify: `main/ai-service/tests/test_backend_client.py`
- Create: `main/ai-service/tests/test_deletion_worker.py`

**Interfaces:**
- Consumes: RabbitMQ `PaperDeleteTaskMessage(paper_id, job_id)`.
- Produces: `BackendCallbackClient.report_paper_milvus_deleted(paper_id: int, job_id: int)`.

- [ ] **Step 1: Add failing AI callback and worker tests**

Add to `test_backend_client.py`:

```python
def test_milvus_delete_callback_includes_job_id(monkeypatch) -> None:
    requests = []

    def fake_urlopen(http_request, timeout):
        requests.append(http_request)
        return FakeResponse()

    monkeypatch.setattr(backend_client.request, "urlopen", fake_urlopen)
    BackendCallbackClient("http://localhost:8080", "token").report_paper_milvus_deleted(4001, 77)

    assert requests[0].method == "DELETE"
    assert requests[0].full_url.endswith("/api/v1/internal/papers/4001/milvus-delete?jobId=77")
```

Create `test_deletion_worker.py`:

```python
from app.deletion.worker import PaperDeleteTaskMessage, PaperDeleteWorker


class Store:
    def __init__(self):
        self.deleted = []

    def delete_paper(self, paper_id: int) -> None:
        self.deleted.append(paper_id)


class Backend:
    def __init__(self):
        self.callbacks = []

    def report_paper_milvus_deleted(self, paper_id: int, job_id: int) -> None:
        self.callbacks.append((paper_id, job_id))


def test_worker_forwards_job_id_to_callback() -> None:
    store = Store()
    backend = Backend()
    PaperDeleteWorker(store, backend).handle(PaperDeleteTaskMessage(paper_id=4001, job_id=77))
    assert store.deleted == [4001]
    assert backend.callbacks == [(4001, 77)]
```

- [ ] **Step 2: Run the AI tests and witness RED**

Run from `main/ai-service`:

```powershell
python -m pytest tests/test_backend_client.py tests/test_deletion_worker.py -q
```

Expected: callback method accepts only one ID and the worker omits `job_id`.

- [ ] **Step 3: Implement the minimal callback propagation**

Change the client:

```python
def report_paper_milvus_deleted(self, paper_id: int, job_id: int) -> None:
    request_obj = request.Request(
        f"{self._backend_base_url}/api/v1/internal/papers/{paper_id}/milvus-delete?jobId={job_id}",
        headers={"X-PaperX-Internal-Token": self._internal_token},
        method="DELETE",
    )
    with request.urlopen(request_obj, timeout=10):
        pass
```

Change the worker call to:

```python
self._backend_client.report_paper_milvus_deleted(message.paper_id, message.job_id)
```

- [ ] **Step 4: Run the AI tests and witness GREEN**

```powershell
python -m pytest tests/test_backend_client.py tests/test_deletion_worker.py -q
```

Expected: both files pass.

- [ ] **Step 5: Commit Task 4**

```powershell
git add main/ai-service/app/core/backend_client.py main/ai-service/app/deletion/worker.py main/ai-service/tests/test_backend_client.py main/ai-service/tests/test_deletion_worker.py
git commit -m "fix: correlate Milvus deletion callbacks"
```

---

### Task 5: Full verification and project progress update

**Files:**
- Modify: `AGENTS.md`
- Review: `docs/superpowers/specs/2026-08-12-deletion-safety-and-cleanup-design.md`
- Review: `docs/superpowers/plans/2026-08-12-deletion-safety-and-cleanup.md`

**Interfaces:**
- Consumes: all completed deletion behavior from Tasks 1–4.
- Produces: verified repository state and dated project-progress evidence.

- [ ] **Step 1: Run Backend deletion and graph regression**

From `main/backend`:

```powershell
mvn "-Dtest=DeletionServiceTest,DeletionRepositoryTest,DeletionApiTest,DeletionIntegrationTest,PaperDeleteCallbackApiTest,PaperApiTest,GraphRepositoryTest,GraphServiceTest,GraphApiTest,GraphApiExpansionTest,GraphTopicClusterTest,GraphMethodTaskDatasetTest" test
```

Expected: all selected tests pass with zero failures and zero errors.

- [ ] **Step 2: Run the complete Backend suite**

```powershell
mvn test
```

Expected: all Backend tests pass. Record the actual test count from Maven output.

- [ ] **Step 3: Run the complete AI suite**

From `main/ai-service`:

```powershell
python -m pytest -q
```

Expected: all AI tests pass, with only the repository's established optional skip if still applicable. Record pass/skip counts.

- [ ] **Step 4: Run the frontend compatibility baseline**

From `main/frontend`:

```powershell
npm test -- --run
npx tsc --noEmit
```

Expected: Vitest and TypeScript both pass. No frontend source change is required for the unchanged success contract.

- [ ] **Step 5: Review the implementation for scope and security regressions**

Run from the repository root:

```powershell
git diff --check
git status --short
git diff --stat e0d2bc8e1..HEAD
rg -n "findCheckByComponent|Graph tables.*do not exist|report_paper_milvus_deleted\(message\.paper_id\)" main/backend main/ai-service
```

Expected: no whitespace errors; the stale graph placeholder and uncorrelated callback are absent; unrelated untracked frontend artifacts remain unstaged.

- [ ] **Step 6: Update `AGENTS.md` development progress**

Add a row dated `2026-08-12` only after Steps 1–5 pass. Use the actual counts in this form:

```markdown
| 已完成（权限、物理清理与全量回归通过） | 删除权限与关联数据清理加固 | 2026-08-12 完成批量删除全量权限预检、删除任务所有权隔离、retrieval_records 命中快照物理删除、论文/知识库真实图谱清理、按目标键更新 deletion_checks，并让 Milvus 回调携带 jobId。预期新增测试后基线为 Backend 193/193、AI 324 passed（1 skipped）、Frontend 78/78 与 tsc --noEmit 通过；提交前以本轮实际输出校正计数。 | `docs/superpowers/specs/2026-08-12-deletion-safety-and-cleanup-design.md`，`docs/superpowers/plans/2026-08-12-deletion-safety-and-cleanup.md` |
```

If the actual totals differ from the predicted totals because test discovery changes, write the observed Maven, pytest, and Vitest totals instead of the predicted values before saving.

- [ ] **Step 7: Commit verification evidence**

```powershell
git add AGENTS.md
git commit -m "docs: record deletion cleanup completion"
```

- [ ] **Step 8: Final verification after the documentation commit**

```powershell
git status --short
git log -5 --oneline
```

Expected: only the user's pre-existing untracked frontend artifacts remain; the recent commits show authorization, physical cleanup, callback correlation, and progress documentation.

---

## Self-Review Result

- Spec coverage: authorization, mixed-batch atomicity, job privacy, retrieval deletion, real graph cleanup, exact checks, knowledge-base cleanup, and Milvus correlation each map to a task and a failing test.
- Placeholder scan: implementation steps contain concrete signatures, SQL, assertions, commands, and expected outcomes. The progress row uses explicit replace-before-save values because counts are only valid after execution.
- Type consistency: `jobId` is `Long` in Java and `int` in Python; the callback query parameter and tests use the same name. `FileAccess.knowledgeBaseId()` is introduced in Task 1 and consumed in Task 2.
- Scope: no migration, dependency, frontend source change, service split, or retrieval JSON rewrite is introduced.
