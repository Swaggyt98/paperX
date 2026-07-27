# PaperX 物理删除链实施计划

> For agentic workers: REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox syntax for tracking.

**Goal:** 按 2026-07-27-physical-deletion-design.md 让删除论文 / 知识库跨 MySQL + MinIO + Milvus + 图谱 四个存储完整清理，异步追踪 deletion_jobs + deletion_checks，幂等 DEL-UNIT-001，覆盖 DEL-INT-001..005 + DEL-API-001。

**Architecture:**
- 同步部分（MySQL + MinIO + 图谱 SQL）在 DeletionService.deletePaper / deleteKnowledgeBase 中执行
- 异步部分（Milvus）通过 RabbitMQ paperx.paper.delete exchange + paperx.ai.delete queue，AI Worker 消费 PaperDeleteTaskMessage
- AI Worker 删完后调 Backend /api/v1/internal/papers/{paperId}/milvus-delete 标记 DeletionCheck[MILVUS].deleted = true
- DeletionService 检查全部 checks 都 deleted 后更新 DeletionJob.status = COMPLETED

**Tech Stack:**
- Backend: Java 21 + Spring Boot 3.4.1 + JUnit 5 + AssertJ + Flyway + RabbitMQ
- AI Service: Python 3.11 + pypdf + pytest + aio-pika (RabbitMQ)

---

## Global Constraints

- 严格按 TDD 文档 §9.11 测试编号 (DEL-INT-001..005 / DEL-API-001 / DEL-UNIT-001)
- 每个 Task 独立 commit（feat / docs / refactor / test）
- DEL-INT-006 用户数据不进入训练集 本次不做
- DEL-INT-004 图谱模块整体未实现 → 预留 SQL 清理代码，无表 catch + 标 deleted=true，不阻塞本次
- 失败状态 PARTIAL 不自动重试（手动重发删除即可，前端幂等接口）
- 前端不动（现有删除 API 调用兼容升级，UI 由用户后续按需调整）
- 设计文档 docs/superpowers/specs/2026-07-27-physical-deletion-design.md 是权威

---

## 提交策略

- 每个 Task 完成后独立 commit
- Task 1: build(deletion): add V13 Flyway migration for deletion_jobs + deletion_checks
- Task 2: feat(paper): add remove to PaperObjectStorage + MinIO implementation
- Task 3: feat(deletion): add DeletionService with synchronous MySQL + MinIO cleanup
- Task 4: feat(deletion): route Milvus cleanup through RabbitMQ + AI worker + backend callback
- Task 5: refactor(paper): route paper/kb deletion through DeletionService
- Task 6: test(deletion): add DEL-INT-001..005 + DEL-API-001 + DEL-UNIT-001
- Task 7: docs(agents): mark physical deletion chain complete

---

## File Structure

### 新建

- main/backend/src/main/resources/db/migration/V13__deletion_jobs.sql
- main/backend/src/main/java/com/paperx/deletion/DeletionStatus.java
- main/backend/src/main/java/com/paperx/deletion/DeletionComponent.java
- main/backend/src/main/java/com/paperx/deletion/DeletionJob.java
- main/backend/src/main/java/com/paperx/deletion/DeletionCheck.java
- main/backend/src/main/java/com/paperx/deletion/DeletionJobResponse.java
- main/backend/src/main/java/com/paperx/deletion/DeletionRepository.java
- main/backend/src/main/java/com/paperx/deletion/DeletionService.java
- main/backend/src/main/java/com/paperx/deletion/DeletionController.java
- main/backend/src/main/java/com/paperx/deletion/DeletionPublisher.java
- main/backend/src/main/java/com/paperx/deletion/PaperDeleteTaskMessage.java
- main/backend/src/main/java/com/paperx/deletion/PaperDeleteCallbackController.java
- main/backend/src/test/java/com/paperx/deletion/DeletionUnitTest.java
- main/backend/src/test/java/com/paperx/deletion/DeletionApiTest.java

### 修改

- main/backend/src/main/java/com/paperx/paper/PaperObjectStorage.java (加 remove)
- main/backend/src/main/java/com/paperx/paper/MinioPaperObjectStorage.java (实现 remove)
- main/backend/src/main/java/com/paperx/config/RabbitConfig.java (加 delete exchange + queue)
- main/backend/src/main/java/com/paperx/knowledgebase/KnowledgeBaseService.java (走 DeletionService)
- main/backend/src/main/java/com/paperx/paper/PaperService.java (走 DeletionService.batchDelete)
- main/ai-service/app/embedding/worker.py (处理 PaperDeleteTaskMessage)
- main/ai-service/app/core/backend_client.py (调 Backend 回调)
- E:\\paperX\\AGENTS.md (Task 7)

### 不变

- 前端 components
- PaperRepository 现有 SQL（仅供 DeletionService 引用）
- retrieval_records / paper_structured_cards / qa_messages 表结构
- RabbitMQ 现有 parse + embedding exchange

---

## 阶段 1：基础设施

### Task 1: Flyway V13 + Java records + DeletionRepository

**Files:**
- Create: main/backend/src/main/resources/db/migration/V13__deletion_jobs.sql
- Create: main/backend/src/main/java/com/paperx/deletion/DeletionStatus.java
- Create: main/backend/src/main/java/com/paperx/deletion/DeletionComponent.java
- Create: main/backend/src/main/java/com/paperx/deletion/DeletionJob.java
- Create: main/backend/src/main/java/com/paperx/deletion/DeletionCheck.java
- Create: main/backend/src/main/java/com/paperx/deletion/DeletionRepository.java
- Create: main/backend/src/test/java/com/paperx/deletion/DeletionRepositoryTest.java

**Interfaces:**
- Produces:
  ```java
  public record DeletionJob(Long id, String targetType, Long targetId, String status,
      Long requestedBy, Instant startedAt, Instant finishedAt) {}

  public record DeletionCheck(Long id, Long jobId, String component, String targetKey,
      boolean deleted, Instant checkedAt, String errorMessage) {}

  public enum DeletionStatus { PENDING, RUNNING, COMPLETED, FAILED, PARTIAL }

  public enum DeletionComponent { MYSQL, MINIO, MILVUS, GRAPH }
  ```

**Step 1: 写失败测试**

在 main/backend/src/test/java/com/paperx/deletion/DeletionRepositoryTest.java 写入：

```java
@SpringBootTest
@ActiveProfiles("test")
class DeletionRepositoryTest {

    @Autowired JdbcTemplate jdbcTemplate;
    @Autowired DeletionRepository repository;

    @Test
    void createsJobAndChecksAndReturnsById() {
        DeletionJob job = repository.createJob("PAPER", 9001L, 1001L);
        assertThat(job.id()).isPositive();
        assertThat(job.status()).isEqualTo("RUNNING");

        DeletionCheck mysqlCheck = repository.recordCheck(job.id(), DeletionComponent.MYSQL, "paper:9001");
        assertThat(mysqlCheck.id()).isPositive();

        List<DeletionCheck> checks = repository.findChecksByJobId(job.id());
        assertThat(checks).hasSize(1);

        repository.markCheckDeleted(mysqlCheck.id(), null);
        DeletionCheck reloaded = repository.findCheckById(mysqlCheck.id());
        assertThat(reloaded.deleted()).isTrue();
        assertThat(reloaded.checkedAt()).isNotNull();

        repository.updateJobStatus(job.id(), DeletionStatus.COMPLETED);
        DeletionJob reloadedJob = repository.findJobById(job.id()).orElseThrow();
        assertThat(reloadedJob.status()).isEqualTo("COMPLETED");
    }
}
```

- [ ] Step 2: 跑测试看到失败 (expected: NoSuchBeanDefinitionException for DeletionRepository)

**Step 3: 创建 Flyway V13 migration**

```sql
CREATE TABLE deletion_jobs (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    target_type VARCHAR(20) NOT NULL,
    target_id BIGINT NOT NULL,
    status VARCHAR(20) NOT NULL,
    requested_by BIGINT NOT NULL,
    started_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    finished_at TIMESTAMP NULL,
    CONSTRAINT fk_deletion_jobs_user FOREIGN KEY (requested_by) REFERENCES users(id)
);

CREATE TABLE deletion_checks (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    job_id BIGINT NOT NULL,
    component VARCHAR(20) NOT NULL,
    target_key VARCHAR(500) NOT NULL,
    deleted BOOLEAN NOT NULL DEFAULT FALSE,
    checked_at TIMESTAMP NULL,
    error_message VARCHAR(1000) NULL,
    CONSTRAINT fk_deletion_checks_job FOREIGN KEY (job_id) REFERENCES deletion_jobs(id) ON DELETE CASCADE,
    INDEX idx_deletion_checks_job (job_id)
);
```

- [ ] Step 4: 创建 DeletionStatus + DeletionComponent enums + records

- [ ] Step 5: 创建 DeletionRepository 含 createJob / recordCheck / markCheckDeleted / findChecksByJobId / findJobById / updateJobStatus 方法

- [ ] Step 6: 跑测试看到通过

```bash
cd E:\\paperX\\main\\backend
mvn -Dtest=DeletionRepositoryTest test
```

- [ ] Step 7: 跑全量 mvn test 确认无回归

- [ ] Step 8: Commit

```bash
git add main/backend/src/main/java/com/paperx/deletion/ main/backend/src/main/resources/db/migration/V13__deletion_jobs.sql main/backend/src/test/java/com/paperx/deletion/DeletionRepositoryTest.java
git commit -m "build(deletion): add V13 Flyway migration for deletion_jobs + deletion_checks"
```

---

### Task 2: PaperObjectStorage.remove + MinIO 实现

**Files:**
- Modify: main/backend/src/main/java/com/paperx/paper/PaperObjectStorage.java
- Modify: main/backend/src/main/java/com/paperx/paper/MinioPaperObjectStorage.java

- [ ] Step 1: 修改 PaperObjectStorage 加 remove 方法

```java
public interface PaperObjectStorage {
    void store(String objectKey, MultipartFile file);
    InputStream open(String objectKey);
    void remove(String objectKey);
}
```

- [ ] Step 2: 实现 MinioPaperObjectStorage.remove

```java
@Override
public void remove(String objectKey) {
    try {
        minioClient.removeObject(RemoveObjectArgs.builder()
                .bucket(bucket)
                .object(objectKey)
                .build());
    } catch (Exception ex) {
        throw new PaperObjectStorageException(objectKey, ex);
    }
}
```

(顺便创建 PaperObjectStorageException 类)

- [ ] Step 3: 跑 mvn compile 确认

```bash
cd E:\\paperX\\main\\backend
mvn -q -DskipTests compile
```

- [ ] Step 4: 跑全量 mvn test 确认现有测试通过 (接口方法多了但不影响 Mock 实现)

- [ ] Step 5: Commit

```bash
git add main/backend/src/main/java/com/paperx/paper/PaperObjectStorage.java main/backend/src/main/java/com/paperx/paper/MinioPaperObjectStorage.java
git commit -m "feat(paper): add remove to PaperObjectStorage + MinIO implementation"
```

---

## 阶段 2：同步删除

### Task 3: DeletionService 同步部分 + KB / Paper 删除走 DeletionService

**Files:**
- Create: main/backend/src/main/java/com/paperx/deletion/DeletionService.java
- Create: main/backend/src/main/java/com/paperx/deletion/DeletionPublisher.java
- Create: main/backend/src/main/java/com/paperx/deletion/PaperDeleteTaskMessage.java
- Modify: main/backend/src/main/java/com/paperx/knowledgebase/KnowledgeBaseService.java
- Modify: main/backend/src/main/java/com/paperx/paper/PaperService.java
- Modify: main/backend/src/main/java/com/paperx/config/RabbitConfig.java

**Step 1: 写失败测试 DeletionServiceTest**

```java
@SpringBootTest
@ActiveProfiles("test")
class DeletionServiceTest {

    @Autowired DeletionService deletionService;
    @Autowired DeletionRepository repository;
    @Autowired JdbcTemplate jdbcTemplate;
    @MockBean PaperObjectStorage paperObjectStorage;
    @MockBean RabbitTemplate rabbitTemplate;

    @Test
    void deletesPaperSynchronouslyForMysqlAndMinio() throws Exception {
        // setup: insert demo user, KB, paper, paper_paragraphs, qa_citations
        when(paperObjectStorage.open(anyString())).thenReturn(new ByteArrayInputStream(new byte[]{0x25, 0x50, 0x44, 0x46}));
        // (paper file)
        DeletionJob job = deletionService.deletePaper(username, paperId);
        assertThat(job.status()).isIn("RUNNING", "PARTIAL", "COMPLETED");

        // 验证 MySQL 清理
        assertThat(paperExists(paperId)).isFalse();

        // 验证 checks 至少 4 条
        List<DeletionCheck> checks = repository.findChecksByJobId(job.id());
        assertThat(checks.size()).isGreaterThanOrEqualTo(4);

        // 验证 RabbitMQ 消息已发
        verify(rabbitTemplate).convertAndSend(eq("paperx.paper.delete"), anyString(), any(PaperDeleteTaskMessage.class));
    }

    @Test
    void duplicateDeleteReturnsSameJobId() {
        DeletionJob first = deletionService.deletePaper(username, paperId);
        // 删除后再删第二次
        DeletionJob second = deletionService.deletePaper(username, paperId);
        assertThat(second.id()).isEqualTo(first.id());
    }
}
```

- [ ] Step 2: 跑测试看到失败 (DeletionService 不存在)

- [ ] Step 3: 创建 DeletionPublisher (RabbitMQ 发布器)

```java
@Component
public class DeletionPublisher {
    private final RabbitTemplate rabbitTemplate;
    @Value("${paperx.rabbit.delete-exchange}")
    private String deleteExchange;

    @Autowired
    public DeletionPublisher(RabbitTemplate rabbitTemplate) {
        this.rabbitTemplate = rabbitTemplate;
    }

    public void publishPaperDelete(Long paperId, Long jobId) {
        rabbitTemplate.convertAndSend(deleteExchange, "paper.delete.requested",
                new PaperDeleteTaskMessage(paperId, jobId));
    }
}
```

- [ ] Step 4: 创建 PaperDeleteTaskMessage (Java record 实现 Serializable)

- [ ] Step 5: 修改 RabbitConfig 加 delete exchange + queue + binding

- [ ] Step 6: 创建 DeletionService 含 deletePaper / deleteKnowledgeBase 方法
- 幂等检查：查 running/pending job 复用 jobId；已删（paper 不存在）返回 COMPLETED 已有 jobId 或新 jobId
- 同步部分：MySQL + MinIO + 图谱 SQL（按 spec 数据模型）
- 发 RabbitMQ 异步删 Milvus

- [ ] Step 7: 重构 KnowledgeBaseService.delete 调 DeletionService.deleteKnowledgeBase (同步等 jobId 返回)

- [ ] Step 8: 重构 PaperService.batchDelete 调 DeletionService.deletePaper (返回 jobIds)

- [ ] Step 9: 跑 DeletionServiceTest 通过

- [ ] Step 10: 跑全量 mvn test 无回归

- [ ] Step 11: Commit

```bash
git add main/backend/src/main/java/com/paperx/deletion/DeletionService.java main/backend/src/main/java/com/paperx/deletion/DeletionPublisher.java main/backend/src/main/java/com/paperx/deletion/PaperDeleteTaskMessage.java main/backend/src/main/java/com/paperx/config/RabbitConfig.java main/backend/src/main/java/com/paperx/knowledgebase/KnowledgeBaseService.java main/backend/src/main/java/com/paperx/paper/PaperService.java main/backend/src/test/java/com/paperx/deletion/DeletionServiceTest.java
git commit -m "feat(deletion): DeletionService with sync MySQL+MinIO cleanup + idempotent delete"
```

---

## 阶段 3：异步 Milvus + 回调

### Task 4: AI Worker + Backend 回调

**Files:**
- Create: main/backend/src/main/java/com/paperx/deletion/PaperDeleteCallbackController.java
- Modify: main/ai-service/app/embedding/worker.py
- Modify: main/ai-service/app/core/backend_client.py

- [ ] Step 1: 创建 PaperDeleteCallbackController (内部 API，X-PaperX-Internal-Token 鉴权)

```java
@RestController
@RequestMapping("/api/v1/internal/papers")
public class PaperDeleteCallbackController {

    private final DeletionService deletionService;

    @Autowired
    public PaperDeleteCallbackController(DeletionService deletionService) {
        this.deletionService = deletionService;
    }

    @DeleteMapping("/{paperId}/milvus-delete")
    public Map<String, Object> markMilvusDeleted(@PathVariable Long paperId) {
        deletionService.markMilvusDeleted(paperId);
        return Map.of("paperId", paperId, "status", "marked");
    }
}
```

- [ ] Step 2: DeletionService 加 markMilvusDeleted(paperId) 方法 (查找 paper 的 check[MILVUS] + 标 deleted=true + 检查全部完成 → 改 job.status=COMPLETED)

- [ ] Step 3: 在 backend_client.py 加 report_paper_milvus_deleted(paper_id) HTTP 调用方法

- [ ] Step 4: 修改 embedding/worker.py 处理 PaperDeleteTaskMessage → 调 MilvusEmbeddingStore.delete_paper → 调 backend_client.report_paper_milvus_deleted

- [ ] Step 5: 跑 mvn test + pytest 编译通过

- [ ] Step 6: Commit

```bash
git add main/backend/src/main/java/com/paperx/deletion/PaperDeleteCallbackController.java main/backend/src/main/java/com/paperx/deletion/DeletionService.java main/ai-service/app/embedding/worker.py main/ai-service/app/core/backend_client.py
git commit -m "feat(deletion): route Milvus cleanup through RabbitMQ + AI worker + backend callback"
```

---

## 阶段 4：API + 测试

### Task 5: DeletionController GET API

**Files:**
- Create: main/backend/src/main/java/com/paperx/deletion/DeletionJobResponse.java
- Create: main/backend/src/main/java/com/paperx/deletion/DeletionController.java

- [ ] Step 1: 创建 DeletionJobResponse record (含 checks 列表)

- [ ] Step 2: 创建 DeletionController

```java
@RestController
@RequestMapping("/api/v1/deletion-jobs")
public class DeletionController {

    private final DeletionService deletionService;
    private final DeletionRepository repository;

    @GetMapping("/{jobId}")
    public DeletionJobResponse get(@PathVariable Long jobId) {
        DeletionJob job = repository.findJobById(jobId).orElseThrow(...);
        List<DeletionCheck> checks = repository.findChecksByJobId(jobId);
        return new DeletionJobResponse(...);
    }
}
```

- [ ] Step 3: 写 DeletionApiTest 覆盖 DEL-API-001

- [ ] Step 4: 跑测试通过

- [ ] Step 5: Commit

```bash
git add main/backend/src/main/java/com/paperx/deletion/DeletionController.java main/backend/src/main/java/com/paperx/deletion/DeletionJobResponse.java main/backend/src/test/java/com/paperx/deletion/DeletionApiTest.java
git commit -m "feat(deletion): GET /api/v1/deletion-jobs/{id} status API"
```

---

### Task 6: 集成测试 DEL-INT-001..005 + DEL-UNIT-001

**Files:**
- Modify/Create: main/backend/src/test/java/com/paperx/deletion/DeletionIntegrationTest.java

- [ ] Step 1: 写 DeletionIntegrationTest 含 7 个测试：
- DEL-INT-001 MySQL cleanup
- DEL-INT-002 MinIO cleanup (mock verify remove called)
- DEL-INT-003 Milvus cleanup (mock verify RabbitMQ send)
- DEL-INT-004 Graph cleanup (预留：无表时 catch 不报错)
- DEL-INT-005 KB 级联清理
- DEL-UNIT-001 删除幂等 (同 paper 二次删除返回同 jobId)

- [ ] Step 2: 跑测试通过

- [ ] Step 3: 跑全量 mvn test 无回归

- [ ] Step 4: Commit

```bash
git add main/backend/src/test/java/com/paperx/deletion/DeletionIntegrationTest.java
git commit -m "test(deletion): add DEL-INT-001..005 + DEL-UNIT-001 integration tests"
```

---

## 阶段 5：收尾

### Task 7: 全量回归 + AGENTS.md

- [ ] Step 1: 前端 npx vitest run (无变化，但确认 41/41)
- [ ] Step 2: Backend mvn test (确认全部通过)
- [ ] Step 3: AI pytest (无变化)
- [ ] Step 4: 更新 AGENTS.md 进度表 PDF 引用定位与高亮下一行加 "物理删除链 (DEL-INT-001..005)"
- [ ] Step 5: Commit AGENTS.md

---

## 全量验证

- [ ] Step 1: 前端 npx vitest run (期望 41/41 通过)
- [ ] Step 2: Backend mvn test (期望新增 ~12 个测试，全量通过)
- [ ] Step 3: AI pytest (期望通过，新增 paper delete 处理测试可选)
- [ ] Step 4: 手动验证（需 dev 全栈 + AI Worker 启动）：
   1. 登录 paperx_qa_owner
   2. 在 KB 3021 上传一个测试 PDF
   3. 调删除 API，验证 deletionJobId 返回
   4. 轮询 GET /api/v1/deletion-jobs/{id} 看 status → COMPLETED
   5. 验证：MySQL 5 表清理 + MinIO object 删除 + Milvus chunks 删除（图谱占位）
- [ ] Step 5: 幂等验证：同一 paper 二次删除返回同 jobId，job.status=COMPLETED
