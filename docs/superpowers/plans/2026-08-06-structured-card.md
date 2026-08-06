# PaperX 结构化阅读卡片 实施计划

> **For agentic workers:** 本次自动化切片仅完成 Backend 基础层；AI 卡片生成与 Frontend 渲染留待后续自动化切片。
> 必读：`docs/superpowers/specs/2026-08-06-structured-card-design.md`

**Goal:** 按设计文档落地 Backend `paper_structured_cards` 模块（V17 migration、Entity/Repository/Service、Internal API、PaperDetailResponse 集成）。
**Tech Stack:** Java 21 + Spring Boot 3.4.1 + JUnit 5 + AssertJ + Flyway + Mockito；保持现有模块化单体结构。

## Global Constraints

- 严格按 TDD §6.2 字段命名（snake_case 列 / camelCase 字段）
- 9 个内容字段全部 `TEXT NULL`
- 状态字段使用 CHECK 约束，状态机 `PENDING → SUCCEEDED|FAILED`
- 现有 DeletionService 通过 FK ON DELETE CASCADE 清理；不在 DeletionService 内重复清理
- 本切片不引入 RabbitMQ 编排 / AI 调用 / Frontend 改动
- 所有新增 / 修改测试在 setUp 内增加 `paper_structured_cards` 清表

## 提交策略

- 一次性提交（Backend 切片）：migration + entity + repository + service + DTO + controller + 集成测试
- 后续提交（AI 切片）：card_generator + RabbitMQ + Backend 回调接收
- 后续提交（Frontend 切片）：PaperDetail 渲染 + FE-E2E-004 验收

## File Structure

### 新建

- `main/backend/src/main/resources/db/migration/V17__paper_structured_cards.sql`
- `main/backend/src/main/java/com/paperx/paper/PaperStructuredCard.java`
- `main/backend/src/main/java/com/paperx/paper/PaperStructuredCardResponse.java`
- `main/backend/src/main/java/com/paperx/paper/PaperStructuredCardInternalRequest.java`
- `main/backend/src/main/java/com/paperx/paper/PaperStructuredCardInternalResponse.java`
- `main/backend/src/main/java/com/paperx/paper/PaperStructuredCardRepository.java`
- `main/backend/src/main/java/com/paperx/paper/PaperStructuredCardService.java`
- `main/backend/src/main/java/com/paperx/paper/PaperStructuredCardCallbackController.java`
- `main/backend/src/main/java/com/paperx/paper/PaperParsedEvent.java`
- `main/backend/src/main/java/com/paperx/paper/CardOrchestrationService.java`
- `main/backend/src/main/java/com/paperx/paper/PaperStructuredCardNotFoundException.java`
- `main/backend/src/main/java/com/paperx/paper/PaperStructuredCardInvalidStatusException.java`
- `main/backend/src/test/java/com/paperx/paper/PaperStructuredCardRepositoryTest.java`
- `main/backend/src/test/java/com/paperx/paper/PaperStructuredCardServiceTest.java`
- `main/backend/src/test/java/com/paperx/paper/PaperStructuredCardInternalApiTest.java`
- `main/backend/src/test/java/com/paperx/paper/PaperStructuredCardDetailApiTest.java`

### 修改

- `main/backend/src/main/java/com/paperx/paper/PaperDetailResponse.java`（新增 `card` 字段）
- `main/backend/src/main/java/com/paperx/paper/PaperService.java`（detail 注入 `card`）
- `main/backend/src/main/java/com/paperx/paper/PaperParseCallbackService.java`（解析成功后发布 `PaperParsedEvent`）
- `main/backend/src/main/java/com/paperx/common/GlobalExceptionHandler.java`（注册新异常）
- 所有现有 setUp 测试：增加 `delete from paper_structured_cards`（按 FK 反向顺序）

### 不变

- Frontend（本次不修改；读取 `card` 字段时按 nullable 处理即可）
- AI service（本次不修改）
- RabbitMQ 编排（本次不实现，由后续切片接入）

## 阶段 1：基础层

### Task 1: Flyway V17 + records + repository

**Files:**
- Create: `main/backend/src/main/resources/db/migration/V17__paper_structured_cards.sql`
- Create: `main/backend/src/main/java/com/paperx/paper/PaperStructuredCard.java`
- Create: `main/backend/src/main/java/com/paperx/paper/PaperStructuredCardResponse.java`
- Create: `main/backend/src/main/java/com/paperx/paper/PaperStructuredCardInternalRequest.java`
- Create: `main/backend/src/main/java/com/paperx/paper/PaperStructuredCardInternalResponse.java`
- Create: `main/backend/src/main/java/com/paperx/paper/PaperStructuredCardRepository.java`

**Step 1: Repository 单测先行（CARD-UNIT-001/002）**

```java
@SpringBootTest
@ActiveProfiles("test")
class PaperStructuredCardRepositoryTest {
    @Autowired JdbcTemplate jdbcTemplate;
    @Autowired PaperStructuredCardRepository repository;
    @Autowired PaperRepository paperRepository;
    @Autowired KnowledgeBaseRepository knowledgeBaseRepository;
    @Autowired UserAccountRepository userAccountRepository;

    private Long ownerId;
    private Long kbId;
    private Long paperId;

    @BeforeEach
    void setUp() {
        jdbcTemplate.update("delete from paper_structured_cards");
        // 现有 setUp 依赖链（与 DeletionIntegrationTest 相同的清表顺序）
        jdbcTemplate.update("delete from qa_citations");
        jdbcTemplate.update("delete from retrieval_records");
        jdbcTemplate.update("delete from qa_messages");
        jdbcTemplate.update("delete from qa_sessions");
        jdbcTemplate.update("delete from paper_paragraphs");
        jdbcTemplate.update("delete from paper_parse_tasks");
        jdbcTemplate.update("delete from papers");
        jdbcTemplate.update("delete from knowledge_bases");
        jdbcTemplate.update("delete from users");
        ownerId = userAccountRepository.create("alice", "hash", "USER");
        kbId = knowledgeBaseRepository.create(ownerId, "kb", "ml", null, null, "PRIVATE", null);
        paperId = paperRepository.createPaper(kbId, ownerId, "a.pdf", "k/a.pdf", "application/pdf", 1024);
        paperRepository.markParsed(paperId, 5);  // 视 PaperRepository 实际接口而定
    }

    @Test
    void upsertOverwritesByPaperId() {
        repository.upsertPending(paperId);
        repository.upsertSucceeded(paperId, sampleFields("v1"), null, null);
        var first = repository.findByPaperId(paperId).orElseThrow();
        assertThat(first.method()).isEqualTo("v1.method");
        assertThat(first.status()).isEqualTo("SUCCEEDED");

        repository.upsertSucceeded(paperId, sampleFields("v2"), null, null);
        var second = repository.findByPaperId(paperId).orElseThrow();
        assertThat(second.method()).isEqualTo("v2.method");
        assertThat(repository.countByPaperId(paperId)).isEqualTo(1);
    }

    @Test
    void findByPaperIdReturnsEmptyWhenAbsent() {
        assertThat(repository.findByPaperId(paperId)).isEmpty();
    }

    @Test
    void recordsFailedStatusAndErrorMessage() {
        repository.upsertFailed(paperId, "CARD_MODEL_FAILED", "boom");
        var card = repository.findByPaperId(paperId).orElseThrow();
        assertThat(card.status()).isEqualTo("FAILED");
        assertThat(card.errorCode()).isEqualTo("CARD_MODEL_FAILED");
        assertThat(card.errorMessage()).isEqualTo("boom");
    }

    private static PaperStructuredCardFields sampleFields(String tag) { ... }
}
```

（详细实现见实际代码）

### Task 2: Service + PaperParsedEvent + CardOrchestrationService

**Files:**
- Create: `main/backend/src/main/java/com/paperx/paper/PaperParsedEvent.java`
- Create: `main/backend/src/main/java/com/paperx/paper/CardOrchestrationService.java`
- Create: `main/backend/src/main/java/com/paperx/paper/PaperStructuredCardService.java`
- Create: `main/backend/src/main/java/com/paperx/paper/PaperStructuredCardNotFoundException.java`
- Create: `main/backend/src/main/java/com/paperx/paper/PaperStructuredCardInvalidStatusException.java`

**Step 1: Service 单测（CARD-INT-001..003）**

略（与 CARD-INT-* 同思路）。

### Task 3: Internal API + PaperDetailResponse 集成

**Files:**
- Create: `main/backend/src/main/java/com/paperx/paper/PaperStructuredCardCallbackController.java`
- Modify: `main/backend/src/main/java/com/paperx/paper/PaperDetailResponse.java`
- Modify: `main/backend/src/main/java/com/paperx/paper/PaperService.java`
- Modify: `main/backend/src/main/java/com/paperx/paper/PaperParseCallbackService.java`
- Modify: `main/backend/src/main/java/com/paperx/common/GlobalExceptionHandler.java`

**Step 1: API 测试（CARD-API-001/002/003）**

略。

### Task 4: 全量回归 + 提交

- 运行 `mvn test`，确保所有现有测试 + 新增测试全部通过
- 更新 `AGENTS.md`「开发进度」栏（标注「本次切片：Backend 基础；AI + Frontend 延后」）
- 单次 commit：`feat(paper): add paper_structured_cards backend foundation (CARD-INT/UNIT/API)`

## Verification Checklist

- [ ] `mvn -f main/backend test` 全绿
- [ ] `PaperDetailResponse.card` 在解析成功但未生成卡片时返回 `null`
- [ ] `paper_structured_cards` 表存在且 FK 正确
- [ ] 内部回调 `POST /api/v1/internal/papers/{paperId}/structured-card` 接受 SUCCEEDED/FAILED 状态，错误码白名单校验生效
- [ ] DeletionService 现有测试通过（CASCADE 自动清理，无须新增）