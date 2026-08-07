# PaperX 知识图谱扩展设计（主题聚类 + 方法-任务-数据集 + 节点交互）

日期：2026-08-06
任务：LOCALA912321-7

## 背景

TDD §9.9 定义 5 个图谱测试用例（GRAPH-INT-001..004 + GRAPH-API-001 + GRAPH-E2E-001）。MVP（2026-07-27-knowledge-graph-design.md）只实现 GRAPH-INT-001（论文关系图），把 GRAPH-INT-002（主题聚类）和 GRAPH-INT-003（方法-任务-数据集）列为后续工作。

依赖：LOCALA912321-6 paper_structured_cards（status=done）已落地，cards.method/datasets/research_problem 可作为图谱派生源。

本设计实现 GRAPH-INT-002 + GRAPH-INT-003 + GRAPH-E2E-001 三个用例，把图谱能力从单一论文关系图升级到三类图谱 + 节点交互。

## 目标

1. **GRAPH-INT-002 主题聚类图**：基于 cards.method + cards.research_problem 文本派生主题关键词，按 Jaccard 相似度贪心聚类 → 主题节点 + 论文-主题边。
2. **GRAPH-INT-003 方法-任务-数据集三元组图**：基于 cards.method / datasets / research_problem 拆分 token → 方法 / 任务 / 数据集节点 + 论文-三元边。
3. **GRAPH-E2E-001 图谱节点点击交互**：前端点击节点（任意类型）展示节点详情 + 关联论文 + 段落链接 + 论文详情入口；后端新增 GET /api/v1/graphs/nodes/{nodeId}。
4. 三类图谱独立懒生成，互不污染数据（同一 KB 内 paper 节点在三类图中各自独立）。
5. 复用现有 paper-relations 的 cache 机制（首次 GET 时派生并写入 graph_nodes/edges，后续直读）。

## 非目标

- 不实现 AI graph_builder 模块（保持 SQL 派生）。
- 不做异步构建（懒生成足够 MVP，< 50 papers 单 KB 同步派生 < 1s）。
- 不实现图谱差异合并 / 三类图叠加视图（前端 tab 切换足够 MVP）。
- 不改 paper_structured_cards schema 或抽取逻辑。
- 不动物理删除链代码（FK ON DELETE CASCADE 自动覆盖三类图）。

## 数据模型

### 复用现有 schema

graph_nodes.node_type 已是 VARCHAR(30)，扩展值：
- PAPER（已有）
- TOPIC（新增）
- METHOD（新增）
- TASK（新增）
- DATASET（新增）

graph_edges.edge_type 已是 VARCHAR(30)，扩展值：
- SAME_METHOD / SHARES_DATASET / SIMILAR_PROBLEM（已有）
- BELONGS_TO_TOPIC（新增，paper 到 topic）
- USES_METHOD（新增，paper 到 method）
- ADDRESSES_TASK（新增，paper 到 task）
- USES_DATASET（新增，paper 到 dataset）

evidence_paragraph_id 已支持；非 PAPER 节点的 paper_id 留空（property 用 properties_json 存关联 paper_ids / paragraph_ids 列表）。

### 不新增 migration

V14 schema 已覆盖所有字段；扩展只新增数据，schema 不动。

### Java records

新增 GraphNodeDetail（用于 GET /graphs/nodes/{id} 响应）：

```java
public record GraphNodeDetail(
    Long id,
    Long kbId,
    String nodeType,
    String label,
    Long paperId,
    String propertiesJson,
    List<RelatedPaper> relatedPapers,
    List<RelatedParagraph> relatedParagraphs
) {}

public record RelatedPaper(Long paperId, String label, String edgeType, Double weight) {}
public record RelatedParagraph(Long paragraphId, Long paperId, Integer pageNo, String quote, String edgeType) {}
```

## 派生算法（纯 SQL + Java 字符串处理）

### 主题聚类（INT-002）

输入：KB 内所有 PARSED 论文的 cards.method + cards.research_problem。

步骤：

1. 每篇 paper 计算 textTokens(method+researchProblem) 集合。
2. 贪心聚类：取 token 数最多的 paper 作为 cluster seed；其他 paper 与所有 cluster 计算 Jaccard 相似度，加入相似度 >= 0.3 的 cluster（取最大相似度）；若都不命中，新建 cluster。
3. 每个 cluster 取 5 个最高频 token 拼成 label（"token1 token2 token3"）。
4. 每个 cluster 创建 1 个 TOPIC 节点（label = 5 token），paper 加入最大相似度的 cluster 并写 BELONGS_TO_TOPIC 边（weight = 相似度）。

阈值：Jaccard >= 0.3；最少 2 篇 paper 才派生主题图（<= 1 篇 空图，GraphResponse 正常返回）。

### 方法-任务-数据集三元组（INT-003）

输入：KB 内所有 PARSED 论文的 cards.method / datasets / research_problem。

步骤：

1. METHOD：从 cards.method 按 [,;\s]+ split + 去停用词 + 长度 > 2 + trim 匹配 唯一 token 集合。
2. DATASET：从 cards.datasets 同样拆分。
3. TASK：从 cards.research_problem 同样拆分。
4. 每个唯一 token 创建 1 个对应类型节点（label = token）。
5. 每篇 paper 与它实际出现的 token 创建对应边（USES_METHOD / USES_DATASET / ADDRESSES_TASK），weight = 1.0。
6. evidence_paragraph_id 留空（MVP 不精确到段；E2E 阶段可补充）。

token 集合 < 2 时图谱为空（正常返回）。

### 复用 cache 机制

每类图谱有独立的 node_type 集合：
- paper-relations：仅 PAPER
- topic-clusters：PAPER + TOPIC（纸节节点同时存在以支持 E2E 跳转）
- method-task-dataset：PAPER + METHOD/TASK/DATASET

关键决策：三类图谱节点混合存储在同一 graph_nodes 表，按 node_type 区分；派生时清空该 KB 内同类节点再重写。

实现：每次 GET 检查 WHERE kb_id=? AND node_type IN (...) 是否有节点；空则派生。

properties_json 列存额外元数据：TOPIC 节点存 {paperIds: [1,2,3], keywords: ["a","b"]}；METHOD/TASK/DATASET 节点存 {paperIds: [...]}。

## API 契约

| 端点 | 方法 | 行为 | 测试编号 |
|---|---|---|---|
| GET /api/v1/knowledge-bases/{kbId}/graphs/paper-relations | 已有 | 论文关系图（保持不变） | GRAPH-INT-001 / API-001 |
| GET /api/v1/knowledge-bases/{kbId}/graphs/topic-clusters | 新 | 主题聚类图（懒生成） | GRAPH-INT-002 |
| GET /api/v1/knowledge-bases/{kbId}/graphs/method-task-dataset | 新 | MTD 三元组图（懒生成） | GRAPH-INT-003 |
| GET /api/v1/graphs/nodes/{nodeId} | 新 | 节点详情：label + nodeType + 关联论文 + 关联段落（限制 5 段） | GRAPH-E2E-001 |

错误码：
- GRAPH_NODE_NOT_FOUND（404）：nodeId 不存在或不属于该 user 的 KB
- GRAPH_FORBIDDEN（403）：KB 不属于当前 user
- 复用现有 ResponseStatusException 风格

## 前端改动

1. graph page 加 tab 切换：paper-relations / topic-clusters / method-task-dataset。
2. PaperGraphView 加 nodeTypes 信息传递 不同类型节点用不同颜色（PAPER 蓝 / TOPIC 紫 / METHOD 绿 / TASK 橙 / DATASET 粉）。
3. 节点点击：
   - PAPER：跳 /papers/{paperId}（保持现有行为）
   - TOPIC / METHOD / TASK / DATASET：弹窗展示 label + 关联论文列表（点击进入详情）+ 段落引用（点击跳转 paper 详情 + 高亮段落）。
4. API client 新增 getTopicClusterGraph(kbId) / getMethodTaskDatasetGraph(kbId) / getGraphNodeDetail(nodeId)。

## 测试策略

| 编号 | 类型 | 描述 |
|---|---|---|
| GRAPH-INT-002 | Integration | 多论文 cards.method/researchProblem -> topic-clusters 图生成 -> TOPIC 节点 + BELONGS_TO_TOPIC 边 weight 合理 |
| GRAPH-INT-003 | Integration | 多论文 cards -> MTD 图生成 -> METHOD/TASK/DATASET 节点 + USES_METHOD/ADDRESSES_TASK/USES_DATASET 边 |
| GRAPH-INT-002-CACHE | Unit | 第二次 GET 直读 cache，不重新派生（generated=false） |
| GRAPH-API-002 | API | GET topic-clusters 返回 nodes/edges 结构正确 |
| GRAPH-API-003 | API | GET method-task-dataset 返回 nodes/edges 结构正确 |
| GRAPH-API-004 | API | GET nodes/{nodeId} 详情含 relatedPapers + relatedParagraphs |
| GRAPH-E2E-001-FRONTEND | Vitest | PaperGraphView 节点点击回调正确传 nodeId |
| GRAPH-INT-004-EXT | Integration | 删除论文后 topic-clusters / MTD 重生成不含该 paper |

## 文件结构

### 新建

- main/backend/src/main/java/com/paperx/graph/GraphNodeDetail.java
- main/backend/src/main/java/com/paperx/graph/RelatedPaper.java
- main/backend/src/main/java/com/paperx/graph/RelatedParagraph.java
- main/backend/src/test/java/com/paperx/graph/GraphTopicClusterTest.java
- main/backend/src/test/java/com/paperx/graph/GraphMethodTaskDatasetTest.java
- main/frontend/src/components/graph/GraphNodeDetailDialog.tsx
- main/frontend/src/tests/GraphNodeDetailDialog.test.tsx

### 修改

- main/backend/src/main/java/com/paperx/graph/GraphRepository.java（+ createEntityNode, findRelatedPapersForNode, findRelatedParagraphsForNode, deleteNodesByKbIdAndTypes）
- main/backend/src/main/java/com/paperx/graph/GraphService.java（+ getOrGenerateTopicClusters, getOrGenerateMethodTaskDataset, getNodeDetail）
- main/backend/src/main/java/com/paperx/graph/GraphController.java（+ 3 个 endpoint）
- main/frontend/src/components/graph/PaperGraphView.tsx（节点类型 + 颜色 + 点击透传 nodeType）
- main/frontend/src/app/knowledge-bases/[id]/graph/page.tsx（tab 切换 + 弹窗）
- main/frontend/src/lib/api.ts（+ 3 个 client method）
- 9 个现有 setUp 测试类（+ graph_nodes 清表已有，仅需确认衍生不影响）

### 不变

- AI 服务（本次不引入 graph_builder）
- 物理删除链代码（FK CASCADE 已覆盖）
- paper_structured_cards schema

## 风险与缓解

| 风险 | 缓解 |
|---|---|
| 主题聚类贪心结果不稳定（不同顺序导致不同 cluster） | 按 paperId 升序遍历 seed，保证 deterministic |
| 节点数爆炸（每篇 paper 都派生多个 METHOD/TASK 节点） | 限 token 长度 > 2 + 简单停用词表（the/a/an/and/of/in/on） |
| 段落引用不精确（cards.method/datasets 是全文级） | MVP 段落引用为空数组，evidence 段落不精确匹配；UI 显示"暂无段落引用" |
| 删除论文后 graph_nodes CASCADE 已存在，但 topic-clusters / MTD 图不会自动重新派生 | 不在删除链强制重派生，下次 GET 自动重新派生（清空该 KB 同类节点再写） |
| reactflow node 颜色渲染 + 点击事件在三种图都工作 | PaperGraphView 接受 nodeType 字段；颜色映射 + onClick 由调用方决定 |
| 弹窗 UI 与现有风格不一致 | 复用 AppShell 内样式 + 简单 modal 类样式（不引入新组件库） |
| 现有 setUp 测试清理遗漏 graph_nodes | 9 个现有 setUp 已加清表语句，本次只需确认不改 schema |

## 提交策略

按 backend -> 前端拆分为多个原子 commit：

1. feat(graph): add GraphNodeDetail + related-records repository methods
2. feat(graph): topic-clusters + method-task-dataset derivation (GRAPH-INT-002/003)
3. test(graph): GRAPH-INT-002 + GRAPH-INT-003 + GRAPH-API-002/003/004 tests
4. feat(graph): GET topic-clusters + method-task-dataset + nodes/{id} endpoints
5. feat(frontend): graph page tabs + node detail dialog + color mapping
6. test(frontend): GRAPH-E2E-001 + graph node dialog test
7. docs(agents): mark graph expansion complete

每步 commit 前本地 mvn -o / npx vitest run 必须通过。