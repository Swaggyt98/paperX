# PaperX 知识图谱 MVP — 论文关系图

日期：2026-07-27

## 背景

TDD §9.9 列出 5 个图谱测试用例：GRAPH-INT-001~004 + GRAPH-API-001 + GRAPH-E2E-001。TDD §7.5 给出 4 个图谱 API 契约。TDD §6.3 定义 graph_nodes + graph_edges 表 schema。TDD §3.2 列出 `graph` 和 `graph_builder` 模块职责。

当前 graph / graph_builder 包只有空 package-info.java / __init__.py。本次落地 MVP 单视图（论文关系图），跳过主题聚类（INT-002）和方法-任务-数据集三元组（INT-003），后续 plan 扩展。

## 目标

1. 新建 `graph_nodes` + `graph_edges` 表存储论文关系图
2. Backend `graph` 模块提供 `GET /api/v1/knowledge-bases/{kbId}/graphs/paper-relations` 返回论文节点 + 关系边
3. SQL 派生关系图：基于 `paper_structured_cards.method`（同方法）+ `datasets`（共享数据集）+ `research_problem`（相似研究问题）
4. 懒生成：首次 GET 图谱时检查 → 无则同步派生一次并存到 graph_nodes/edges → 后续 GET 直接读 graph_nodes/edges
5. 前端 react-flow 集成 + `/app/knowledge-bases/[id]/graph` 页面，节点点击跳到 `/papers/{paperId}`
6. 测试覆盖 GRAPH-INT-001（关系生成）+ GRAPH-API-001（GET）+ GRAPH-INT-004（删除清理，物理删除链已支持占位）+ GRAPH-E2E-001（前端节点点击）

## 非目标

- 不实现 GRAPH-INT-002 主题聚类图（计划 AI 抽取）
- 不实现 GRAPH-INT-003 方法-任务-数据集图（计划 AI 抽取）
- 不实现 AI graph_builder 模块（本次纯 SQL 派生）
- 不实现自动异步构建（懒生成足以满足 MVP）
- 不改 `paper_structured_cards` 表 schema 或 AI 抽取逻辑（cards 数据源缺失是另一个 work item）
- 不动现有 GRAPH-INT-004 物理删除链占位代码（已支持 GRAPH 组件 + catch 标 deleted=true 降级）

## 数据模型

### Flyway V14 migration

```sql
CREATE TABLE graph_nodes (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    kb_id BIGINT NOT NULL,
    node_type VARCHAR(30) NOT NULL,             -- 'PAPER' (MVP) ; 预留 'METHOD'/'TASK'/'DATASET'/'TOPIC' 给后续扩展
    label VARCHAR(500) NOT NULL,
    paper_id BIGINT NULL,
    properties_json JSON NULL,
    CONSTRAINT fk_graph_nodes_kb FOREIGN KEY (kb_id) REFERENCES knowledge_bases(id),
    CONSTRAINT fk_graph_nodes_paper FOREIGN KEY (paper_id) REFERENCES papers(id) ON DELETE CASCADE,
    INDEX idx_graph_nodes_kb (kb_id)
);

CREATE TABLE graph_edges (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    kb_id BIGINT NOT NULL,
    source_id BIGINT NOT NULL,
    target_id BIGINT NOT NULL,
    edge_type VARCHAR(30) NOT NULL,             -- 'SAME_METHOD' / 'SHARES_DATASET' / 'SIMILAR_PROBLEM' (MVP)
    evidence_paragraph_id BIGINT NULL,
    weight DOUBLE NOT NULL DEFAULT 1.0,
    CONSTRAINT fk_graph_edges_kb FOREIGN KEY (kb_id) REFERENCES knowledge_bases(id),
    CONSTRAINT fk_graph_edges_source FOREIGN KEY (source_id) REFERENCES graph_nodes(id) ON DELETE CASCADE,
    CONSTRAINT fk_graph_edges_target FOREIGN KEY (target_id) REFERENCES graph_nodes(id) ON DELETE CASCADE,
    INDEX idx_graph_edges_kb (kb_id)
);
```

预留字段（`paper_id`/`properties_json`/`evidence_paragraph_id`/`weight`）让后续 INT-002/003 可以扩展。

### Java records

```java
public record GraphNode(Long id, Long kbId, String nodeType, String label,
                        Long paperId, String propertiesJson) {}

public record GraphEdge(Long id, Long kbId, Long sourceId, Long targetId,
                        String edgeType, Long evidenceParagraphId, Double weight) {}

public record GraphResponse(List<GraphNode> nodes, List<GraphEdge> edges, boolean generated) {}
```

`generated` 字段表示本次调用是 freshly generated（懒生成命中）还是 cached（之前已生成）。

## 关系图派生算法（SQL）

输入：`kbId`。步骤：

1. **收集节点候选**：查询 `paper_structured_cards` 拿该 KB 下所有 paper 的 card
2. **创建节点**：每个 paper 一个 `GraphNode` (node_type=PAPER, label=paper.originalFilename, paper_id=paper.id)
3. **派生边**（三种类型，O(n²) 配对 / KB 下 paper 通常 < 100）：
   - **SAME_METHOD**：Paper A.method == Paper B.method（非 NULL 且 trim 后精确匹配）→ 边 weight=1.0，evidence_paragraph_id=min(A.id, B.id) - paper_paragraphs.id
   - **SHARES_DATASET**：A.datasets ∩ B.datasets ≠ ∅（用 MySQL JSON_OVERLAPS 或 LIKE 关键词匹配）→ 边 weight=交集数
   - **SIMILAR_PROBLEM**：A.research_problem 与 B.research_problem 关键词相似（用 LIKE in 子串 + Jaccard 系数 ≥ 0.5）→ 边 weight=jaccard
4. **持久化**：INSERT graph_nodes + graph_edges（无更新，全部新）

**MVP 简化**：方法/任务精确字符串匹配；数据集用 LIKE 取首个数据集关键词；研究问题相似度 ≥0.5。前端可调阈值。

## API 契约

| 端点 | 方法 | 行为 | 测试编号 |
|---|---|---|---|
| `GET /api/v1/knowledge-bases/{kbId}/graphs/paper-relations` | 新 | 懒生成关系图，返回 GraphResponse | GRAPH-API-001 |
| `GET /api/v1/graphs/nodes/{nodeId}` | 新（MVP 可选）| 返回节点详情 + 相关段落 + 论文链接 | 不在 MVP |

MVP 范围只实现第一个端点。

## 懒生成策略

```java
public GraphResponse getPaperRelations(Long kbId, String username) {
    // 1. 验证 KB 归属
    // 2. 查 graph_nodes WHERE kb_id = ? LIMIT 1
    // 3. 如果空：调 derivePaperRelations(kbId) → 写库 → generated=true
    // 4. 如果有：读所有 nodes + edges → generated=false
    // 5. 返回 GraphResponse
}
```

同一 KB 第二次请求直接读已生成的图（O(1) 查表）。删除论文触发的 GRAPH-INT-004（物理删除链 ON DELETE CASCADE）会自动清相关节点边，下次 GET 触发重新生成。

## 测试

| 编号 | 类型 | 描述 |
|---|---|---|
| GRAPH-INT-001 | Integration | 多篇论文解析完成（含 paper_structured_cards 字段）→ 构建图谱 → 生成 SAME_METHOD / SHARES_DATASET / SIMILAR_PROBLEM 边，weight 合理 |
| GRAPH-INT-004 | Integration | 删除论文 → 关联的 graph_nodes / graph_edges 被 ON DELETE CASCADE 清掉（已支持） |
| GRAPH-API-001 | API | GET graphs/paper-relations → 返回 nodes, edges 结构正确 |
| GRAPH-E2E-001 | E2E | 前端打开 `/knowledge-bases/[id]/graph` → 节点显示 → 点击节点 → 跳到 `/papers/{paperId}` 详情 |

## 文件结构

### 新建

- main/backend/src/main/resources/db/migration/V14__graph_tables.sql
- main/backend/src/main/java/com/paperx/graph/GraphNode.java
- main/backend/src/main/java/com/paperx/graph/GraphEdge.java
- main/backend/src/main/java/com/paperx/graph/GraphResponse.java
- main/backend/src/main/java/com/paperx/graph/GraphRepository.java
- main/backend/src/main/java/com/paperx/graph/GraphService.java
- main/backend/src/main/java/com/paperx/graph/GraphController.java
- main/backend/src/test/java/com/paperx/graph/GraphRepositoryTest.java
- main/backend/src/test/java/com/paperx/graph/GraphServiceTest.java
- main/backend/src/test/java/com/paperx/graph/GraphApiTest.java
- main/frontend/src/components/graph/PaperGraphView.tsx
- main/frontend/src/app/knowledge-bases/[id]/graph/page.tsx

### 修改

- main/backend/src/test/java/com/paperx/deletion/DeletionIntegrationTest.java（验证 GRAPH-INT-004 — 物理删除链已支持）
- main/backend/src/test/java/com/paperx/auth/AuthApiTest.java（如果 setUp 需要清理 graph_nodes/edges）
- main/backend/src/test/java/com/paperx/knowledgebase/KnowledgeBaseApiTest.java（同上）
- main/backend/src/test/java/com/paperx/paper/{PaperApiTest,PaperInternalApiTest,PaperParseCallbackApiTest,PaperParseCallbackBboxTest}.java（同上）
- main/backend/src/test/java/com/paperx/qa/{QaMessageApiTest,QaSessionApiTest}.java（同上）
- main/backend/src/test/java/com/paperx/citation/CitationApiTest.java（同上）
- main/frontend/src/app/knowledge-bases/[id]/page.tsx（加"查看关系图"入口跳转）
- main/frontend/package.json（加 reactflow 依赖）

### 不变

- 前端其他组件
- AI 服务（本次不引入 AI graph_builder）
- 物理删除链代码（已支持 GRAPH 组件；本次测试覆盖 GRAPH-INT-004 验证它真的工作）

## 风险

| 风险 | 缓解 |
|---|---|
| paper_structured_cards 全 NULL（13 papers 0 cards），MVP 无数据可视化 | 测试用 fixture INSERT；真实数据由后续 cards 抽取工作补 |
| 数据量 < 2 篇 paper 时图谱为空 | GraphResponse.nodes.length == 0 正常返回（前端显示"暂无关系图"）|
| O(n²) 派生在 KB papers 数百时慢 | MVP < 50 papers 不构成瓶颈；后续可缓存 + 异步 |
| reactflow v11+ 与 React 19 兼容 | 选 reactflow ^11.x（支持 React 19）；测试覆盖渲染 |
| 前端知识库详情页加图谱入口破坏现有 UI | 新增"查看关系图"按钮放工具栏，不改现有布局 |
| 物理删除链删除论文时 graph_nodes.evidence_paragraph_id FK 引用的 paragraph 已被先删 | ON DELETE CASCADE 自动级联 |