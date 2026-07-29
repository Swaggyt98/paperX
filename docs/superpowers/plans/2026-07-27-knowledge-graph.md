# PaperX 知识图谱 MVP 实施计划

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox syntax for tracking.

**Goal:** 按 2026-07-27-knowledge-graph-design.md 在 MVP 范围实现论文关系图（GRAPH-INT-001 + GRAPH-API-001 + GRAPH-INT-004 + GRAPH-E2E-001）。

**Tech Stack:**
- Backend: Java 21 + Spring Boot 3.4.1 + JUnit 5 + AssertJ + Flyway + Mockito
- Frontend: Next.js 15 + React 19 + TypeScript + Vitest + React Testing Library + reactflow ^11

---

## Global Constraints

- 严格按 TDD §9.9 测试编号
- MVP 范围：单视图论文关系图，跳过 INT-002（主题聚类）和 INT-003（方法-任务-数据集）
- 数据源：SQL 派生 paper_structured_cards.method/datasets/research_problem，不引入 AI graph_builder
- 触发：懒生成（GET 时检查 + 一次派生到 graph_nodes/edges）
- 前端：reactflow 画力导向图；点击节点跳 `/papers/{paperId}`
- GRAPH-INT-004 由物理删除链 ON DELETE CASCADE 已支持；本次只验证覆盖
- paper_structured_cards 数据缺失不阻塞 MVP（测试用 fixture）

---

## 提交策略

- 每个 Task 完成后独立 commit
- Task 1: build(graph): add V14 Flyway migration for graph_nodes + graph_edges
- Task 2: feat(graph): add GraphRepository + SQL paper-relations derivation
- Task 3: feat(graph): add GraphService lazy-generate + GET endpoints
- Task 4: test(graph): add GRAPH-INT-001 + GRAPH-INT-004 + GRAPH-API-001 tests
- Task 5: feat(graph): add React frontend PaperGraphView + knowledge-bases/[id]/graph page
- Task 6: docs(agents): mark knowledge graph MVP complete

---

## File Structure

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
- main/frontend/src/tests/PaperGraphView.test.tsx
- main/frontend/src/app/knowledge-bases/[id]/graph/page.tsx

### 修改

- main/backend/src/test/java/com/paperx/auth/AuthApiTest.java（setUp 加 graph_nodes/edges 清表）
- main/backend/src/test/java/com/paperx/knowledgebase/KnowledgeBaseApiTest.java（同上）
- main/backend/src/test/java/com/paperx/paper/PaperApiTest.java（同上）
- main/backend/src/test/java/com/paperx/paper/PaperInternalApiTest.java（同上）
- main/backend/src/test/java/com/paperx/paper/PaperParseCallbackApiTest.java（同上）
- main/backend/src/test/java/com/paperx/paper/PaperParseCallbackBboxTest.java（同上）
- main/backend/src/test/java/com/paperx/qa/QaMessageApiTest.java（同上）
- main/backend/src/test/java/com/paperx/qa/QaSessionApiTest.java（同上）
- main/backend/src/test/java/com/paperx/citation/CitationApiTest.java（同上）
- main/frontend/src/app/knowledge-bases/[id]/page.tsx（加"查看关系图"按钮）
- main/frontend/package.json（加 reactflow ^11.x）
- E:\\paperX\\AGENTS.md（Task 6）

### 不变

- 前端其他组件
- AI 服务（本次不引入 AI graph_builder）
- 物理删除链代码（GRAPH-INT-004 验证已支持）
- paper_structured_cards 表（数据补全是后续 work item）

---

## 阶段 1：基础设施

### Task 1: Flyway V14 + GraphNode/Edge records

**Files:**
- Create: main/backend/src/main/resources/db/migration/V14__graph_tables.sql
- Create: main/backend/src/main/java/com/paperx/graph/GraphNode.java
- Create: main/backend/src/main/java/com/paperx/graph/GraphEdge.java
- Create: main/backend/src/main/java/com/paperx/graph/GraphResponse.java

**Step 1: 写失败测试 GraphRepositoryTest**

```java
@SpringBootTest
@ActiveProfiles("test")
class GraphRepositoryTest {
    @Autowired JdbcTemplate jdbcTemplate;
    @Autowired GraphRepository repository;

    @BeforeEach
    void setUp() {
        jdbcTemplate.update("delete from graph_edges");
        jdbcTemplate.update("delete from graph_nodes");
        // 标准清表（与 DeletionRepositoryTest 同样的依赖清理链）
        jdbcTemplate.update("delete from qa_citations");
        // ... (与其他测试相同的清表顺序)
    }

    @Test
    void createsAndReadsNodesAndEdgesForKb() {
        GraphNode nodeA = repository.createPaperNode(3001L, 4001L, "alice.pdf");
        GraphNode nodeB = repository.createPaperNode(3001L, 4002L, "bob.pdf");
        GraphEdge edge = repository.createEdge(nodeA.id(), nodeB.id(), "SAME_METHOD", 1.0);
        assertThat(nodeA.id()).isPositive();
        assertThat(edge.id()).isPositive();

        List<GraphNode> nodes = repository.findNodesByKbId(3001L);
        assertThat(nodes).hasSize(2);
        List<GraphEdge> edges = repository.findEdgesByKbId(3001L);
        assertThat(edges).hasSize(1);
    }

    @Test
    void returnsEmptyForKbWithoutGraph() {
        assertThat(repository.findNodesByKbId(9999L)).isEmpty();
        assertThat(repository.findEdgesByKbId(9999L)).isEmpty();
    }
}
```

- [ ] Step 2: 跑测试看到失败 (`NoSuchBeanDefinitionException: GraphRepository`)

**Step 3: 创建 V14 migration**

```sql
CREATE TABLE graph_nodes (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    kb_id BIGINT NOT NULL,
    node_type VARCHAR(30) NOT NULL,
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
    edge_type VARCHAR(30) NOT NULL,
    evidence_paragraph_id BIGINT NULL,
    weight DOUBLE NOT NULL DEFAULT 1.0,
    CONSTRAINT fk_graph_edges_kb FOREIGN KEY (kb_id) REFERENCES knowledge_bases(id),
    CONSTRAINT fk_graph_edges_source FOREIGN KEY (source_id) REFERENCES graph_nodes(id) ON DELETE CASCADE,
    CONSTRAINT fk_graph_edges_target FOREIGN KEY (target_id) REFERENCES graph_nodes(id) ON DELETE CASCADE,
    INDEX idx_graph_edges_kb (kb_id)
);
```

**Step 4: 创建 GraphNode / GraphEdge / GraphResponse records**

- [ ] Step 5: 跑全量 mvn test 确认期望失败（GraphRepository 不存在导致 @Autowired 失败）

---

### Task 2: GraphRepository + SQL paper-relations derivation

**Files:**
- Create: main/backend/src/main/java/com/paperx/graph/GraphRepository.java

- [ ] Step 1: 改测试加派生相关 case

```java
@Test
void deletesByPaperIdCascades() {
    GraphNode nodeA = repository.createPaperNode(3001L, 4001L, "a.pdf");
    GraphNode nodeB = repository.createPaperNode(3001L, 4002L, "b.pdf");
    repository.createEdge(nodeA.id(), nodeB.id(), "SAME_METHOD", 1.0);
    repository.deleteByPaperId(4001L);
    assertThat(repository.findNodesByKbId(3001L)).extracting(GraphNode::paperId).doesNotContain(4001L);
}
```

- [ ] Step 2: 跑测试看到失败（GraphRepository 不存在）

- [ ] Step 3: 创建 GraphRepository 含方法 createPaperNode / createEdge / findNodesByKbId / findEdgesByKbId / deleteByPaperId

- [ ] Step 4: 跑测试通过

- [ ] Step 5: 跑全量 mvn test 确认无回归

- [ ] Step 6: Commit `build(graph): add V14 Flyway migration for graph_nodes + graph_edges`

```bash
git add main/backend/src/main/resources/db/migration/V14__graph_tables.sql main/backend/src/main/java/com/paperx/graph/ main/backend/src/test/java/com/paperx/graph/
git commit -m "build(graph): add V14 Flyway migration + GraphRepository + GraphNode/Edge records"
```

---

## 阶段 2：服务层

### Task 3: GraphService 懒生成关系图

**Files:**
- Create: main/backend/src/main/java/com/paperx/graph/GraphService.java

- [ ] Step 1: 写失败测试 GraphServiceTest

```java
@SpringBootTest
@ActiveProfiles("test")
class GraphServiceTest {
    @Autowired GraphService service;
    @Autowired GraphRepository repository;
    @Autowired JdbcTemplate jdbcTemplate;
    // 注入 fixtures

    @Test
    void generatesSameMethodEdgesForMatchingMethods() {
        // fixture: 2 papers, cards with same method
        GraphResponse response = service.getOrGeneratePaperRelations(3001L, "demo");
        assertThat(response.generated()).isTrue();
        assertThat(response.edges()).hasSize(1);
        assertThat(response.edges().get(0).edgeType()).isEqualTo("SAME_METHOD");
        assertThat(response.nodes()).hasSize(2);
    }

    @Test
    void returnsCachedGraphOnSecondCall() {
        service.getOrGeneratePaperRelations(3001L, "demo");
        GraphResponse response = service.getOrGeneratePaperRelations(3001L, "demo");
        assertThat(response.generated()).isFalse();
    }

    @Test
    void generatesSharesDatasetEdgesForCommonDatasets() { ... }
    @Test
    void generatesSimilarProblemEdgesForOverlappingProblems() { ... }
    @Test
    void emptyKbReturnsEmptyGraph() { ... }
}
```

- [ ] Step 2: 跑测试看到失败

- [ ] Step 3: 创建 GraphService 含 `getOrGeneratePaperRelations(kbId, username)` 方法
  - 验证 KB 归属
  - 查 graph_nodes WHERE kb_id；空则 derivePaperRelations(kbId)
  - derivePaperRelations: SQL JOIN papers + paper_structured_cards，pair-wise 计算边（同方法 / 共享数据集 / 相似问题）
  - 返 generated=true + 节点边列表
  - 已存在返 generated=false

- [ ] Step 4: 跑测试通过

- [ ] Step 5: 全量 mvn test 无回归

- [ ] Step 6: Commit `feat(graph): add GraphService with lazy paper-relations derivation`

---

## 阶段 3：API + 测试

### Task 4: GraphController + GRAPH-API-001 测试

**Files:**
- Create: main/backend/src/main/java/com/paperx/graph/GraphController.java
- Create: main/backend/src/test/java/com/paperx/graph/GraphApiTest.java

- [ ] Step 1: 写 GRAPH-API-001 测试 + 验证 GRAPH-INT-004 物理删除清理

```java
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class GraphApiTest {
    // setup + fixtures

    @Test
    @WithMockUser(username = "demo")
    void getReturnsGeneratedGraph() throws Exception {
        mockMvc.perform(get("/api/v1/knowledge-bases/{kbId}/graphs/paper-relations", 3001L))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nodes.length()").value(2))
                .andExpect(jsonPath("$.edges.length()").value(1))
                .andExpect(jsonPath("$.generated").value(true));
    }

    @Test
    @WithMockUser(username = "demo")
    void getReturnsForbiddenForOtherUser() throws Exception {
        mockMvc.perform(get("/api/v1/knowledge-bases/{kbId}/graphs/paper-relations", 3001L))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(username = "demo")
    void graphInt004_paperDeletionClearsGraph() {
        // 生成图谱 + 删除某 paper → 相关 node/edge 应被 ON DELETE CASCADE 清掉
        service.getOrGeneratePaperRelations(3001L, "demo");
        deletionService.deletePaper("demo", 4001L);
        GraphResponse response = repository.findNodesByKbId(3001L).isEmpty()
                ? null : new GraphResponse(repository.findNodesByKbId(3001L), repository.findEdgesByKbId(3001L), false);
        // 再次 GET 触发重新生成（因为 paper 已删）
        GraphResponse regenerated = service.getOrGeneratePaperRelations(3001L, "demo");
        assertThat(regenerated.nodes()).extracting(GraphNode::paperId).doesNotContain(4001L);
    }
}
```

- [ ] Step 2: 跑测试看到失败（Controller 不存在）

- [ ] Step 3: 创建 GraphController `GET /api/v1/knowledge-bases/{kbId}/graphs/paper-relations`

- [ ] Step 4: 跑测试通过

- [ ] Step 5: 全量 mvn test 无回归

- [ ] Step 6: Commit `feat(graph): GET paper-relations endpoint + GRAPH-INT-001/API-001/004 tests`

---

## 阶段 4：前端

### Task 5: React frontend react-flow + graph 页面

**Files:**
- Modify: main/frontend/package.json（加 reactflow ^11.x）
- Create: main/frontend/src/components/graph/PaperGraphView.tsx
- Create: main/frontend/src/tests/PaperGraphView.test.tsx
- Create: main/frontend/src/app/knowledge-bases/[id]/graph/page.tsx
- Modify: main/frontend/src/app/knowledge-bases/[id]/page.tsx

- [ ] Step 1: 装 `reactflow ^11.x` + commit package.json/package-lock.json

- [ ] Step 2: 写失败测试 PaperGraphView.test.tsx

```ts
import { render, screen } from "@testing-library/react";
import { PaperGraphView } from "@/components/graph/PaperGraphView";

it("renders nodes with labels", () => {
  render(
    <PaperGraphView
      nodes={[{ id: 1, label: "alice.pdf" }]}
      edges={[{ id: 10, source: 1, target: 2, weight: 1, edgeType: "SAME_METHOD" }]}
      onNodeClick={vi.fn()}
    />
  );
  expect(screen.getByText("alice.pdf")).toBeInTheDocument();
});
```

- [ ] Step 3: 跑测试看到失败（reactflow 未装 / 组件不存在）

- [ ] Step 4: 创建 PaperGraphView.tsx

```tsx
"use client";
import { ReactFlow, Background, Controls } from "reactflow";
import "reactflow/dist/style.css";

export function PaperGraphView({ nodes, edges, onNodeClick }) {
  const flowNodes = nodes.map((n) => ({
    id: String(n.id), data: { label: n.label }, position: { x: 0, y: 0 },
  }));
  const flowEdges = edges.map((e) => ({
    id: String(e.id), source: String(e.source), target: String(e.target),
    label: e.edgeType, animated: false,
  }));
  return (
    <div data-testid="paper-graph-view" style={{ height: 600 }}>
      <ReactFlow nodes={flowNodes} edges={flowEdges} onNodeClick={(_, node) => onNodeClick(Number(node.id))} fitView>
        <Background />
        <Controls />
      </ReactFlow>
    </div>
  );
}
```

- [ ] Step 5: 跑测试通过

- [ ] Step 6: 创建 graph page (`/knowledge-bases/[id]/graph/page.tsx`)

```tsx
"use client";
import { useEffect, useState } from "react";
import { useParams, useRouter } from "next/navigation";
import { apiClient } from "@/lib/api";
import { PaperGraphView } from "@/components/graph/PaperGraphView";

export default function GraphPage() {
  const { id } = useParams<{ id: string }>();
  const router = useRouter();
  const [data, setData] = useState<{ nodes: any[]; edges: any[] } | null>(null);
  useEffect(() => {
    apiClient.getPaperRelationGraph(id).then(setData);
  }, [id]);
  if (!data) return <p>加载关系图中…</p>;
  return (
    <PaperGraphView
      nodes={data.nodes}
      edges={data.edges}
      onNodeClick={(nodeId) => {
        const node = data.nodes.find((n) => n.id === nodeId);
        router.push(`/papers/${node.paperId}`);
      }}
    />
  );
}
```

- [ ] Step 7: apiClient 新增 `getPaperRelationGraph(kbId)` 方法

- [ ] Step 8: knowledge-bases/[id]/page.tsx 加"查看关系图"按钮（跳转 `/knowledge-bases/{id}/graph`）

- [ ] Step 9: 前端 vitest 全量通过

- [ ] Step 10: Commit `feat(graph): add react-flow PaperGraphView + graph page`

```bash
git add main/frontend/src/components/graph/ main/frontend/src/app/knowledge-bases/ main/frontend/src/lib/api.ts main/frontend/package.json main/frontend/package-lock.json
git commit -m "feat(graph): add react-flow PaperGraphView + knowledge-bases/[id]/graph page"
```

---

## 阶段 5：收尾

### Task 6: 全量回归 + AGENTS.md

- [ ] Step 1: Backend `mvn test` 通过
- [ ] Step 2: 前端 `npx vitest run` 通过
- [ ] Step 3: AI `pytest` 通过（本次未改）
- [ ] Step 4: 更新 AGENTS.md 进度表"PDF 引用定位与高亮（v2）"下方加"知识图谱 MVP（GRAPH-INT-001/API-001/INT-004）"
- [ ] Step 5: Commit

```bash
git add AGENTS.md
git commit -m "docs(agents): mark knowledge graph MVP complete"
```

---

## 全量验证

- [ ] Step 1: Backend `mvn test` 期望 ~127 passed（113 + 14 新增）
- [ ] Step 2: 前端 `npx vitest run` 期望 ~43 passed（41 + 2 新增）
- [ ] Step 3: AI `pytest` 期望 108 passed（无变化）
- [ ] Step 4: 手动验证（可选）：
  1. 启动 dev 全栈
  2. 登录 → 进 KB 3021 → 新建会话，问 DINO 相关问题
  3. 等 AI 回答（如 cards 自动生成，看后续 work）
  4. 进 KB 详情 → "查看关系图"
  5. 应该看到 react-flow 渲染论文节点（基于现有 paper 关系）