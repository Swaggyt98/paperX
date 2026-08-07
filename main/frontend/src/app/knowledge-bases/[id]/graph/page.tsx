"use client";

import { useCallback, useEffect, useState } from "react";
import { useParams, useRouter } from "next/navigation";
import { AppShell } from "@/components/app/AppShell";
import { PaperGraphView, GraphNode, GraphEdge } from "@/components/graph/PaperGraphView";
import { GraphNodeDetailDialog } from "@/components/graph/GraphNodeDetailDialog";
import { apiClient } from "@/lib/api";

type GraphKind = "paper-relations" | "topic-clusters" | "method-task-dataset";

const TABS: { id: GraphKind; label: string; description: string }[] = [
  { id: "paper-relations", label: "论文关系", description: "SAME_METHOD / SHARES_DATASET / SIMILAR_PROBLEM" },
  { id: "topic-clusters", label: "主题聚类", description: "基于 method + researchProblem 的 Jaccard 主题节点" },
  { id: "method-task-dataset", label: "方法-任务-数据集", description: "METHOD/TASK/DATASET 三元组节点" },
];

export default function KnowledgeBaseGraphPage() {
  const params = useParams<{ id: string }>();
  const id = params.id;
  const router = useRouter();
  const [kind, setKind] = useState<GraphKind>("paper-relations");
  const [data, setData] = useState<{ nodes: GraphNode[]; edges: GraphEdge[]; generated: boolean } | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [loading, setLoading] = useState(false);
  const [dialogNodeId, setDialogNodeId] = useState<number | null>(null);

  const loadGraph = useCallback(
    async (k: GraphKind) => {
      setLoading(true);
      setError(null);
      setData(null);
      try {
        const fetch =
          k === "paper-relations"
            ? apiClient.getPaperRelationGraph(id as string)
            : k === "topic-clusters"
              ? apiClient.getTopicClusterGraph(id as string)
              : apiClient.getMethodTaskDatasetGraph(id as string);
        const response = await fetch;
        setData({
          nodes: response.nodes.map((n) => ({
            id: n.id,
            label: n.label,
            nodeType: n.nodeType,
            paperId: n.paperId ?? undefined,
          })),
          edges: response.edges.map((e) => ({
            id: e.id,
            source: e.sourceId,
            target: e.targetId,
            edgeType: e.edgeType,
            weight: e.weight,
          })),
          generated: response.generated,
        });
      } catch (err: unknown) {
        const code = err && typeof err === "object" && "code" in err ? String((err as { code: unknown }).code) : "GRAPH_LOAD_FAILED";
        setError(code);
      } finally {
        setLoading(false);
      }
    },
    [id]
  );

  useEffect(() => {
    loadGraph(kind).catch(() => undefined);
  }, [kind, loadGraph]);

  return (
    <AppShell title="关系图" eyebrow={"KB " + id}>
      <nav style={{ display: "flex", gap: 8, marginBottom: 16 }} role="tablist">
        {TABS.map((tab) => (
          <button
            key={tab.id}
            type="button"
            role="tab"
            aria-selected={kind === tab.id}
            onClick={() => setKind(tab.id)}
            className={kind === tab.id ? "button" : "button button-secondary"}
          >
            {tab.label}
          </button>
        ))}
      </nav>
      <p className="meta">{TABS.find((t) => t.id === kind)?.description}</p>

      {error && <p className="error-text">加载关系图失败：{error}</p>}
      {loading && <p>加载关系图中…</p>}

      {data && (
        <>
          <p>
            {data.nodes.length === 0
              ? "该知识库暂无可用节点（论文结构化卡片为空或数量不足）。"
              : data.edges.length === 0
                ? `共 ${data.nodes.length} 个节点 / 0 条边（论文结构化卡片为空，无法派生关系）`
                : `共 ${data.nodes.length} 个节点 / ${data.edges.length} 条边${data.generated ? "（首次生成）" : "（缓存）"}`}
          </p>
          <PaperGraphView
            nodes={data.nodes}
            edges={data.edges}
            onNodeClick={(nodeId, nodeType) => {
              if (nodeType === "PAPER" || nodeType === undefined) {
                const node = data.nodes.find((n) => n.id === nodeId);
                if (node?.paperId) {
                  router.push(`/papers/${node.paperId}`);
                  return;
                }
              }
              setDialogNodeId(nodeId);
            }}
          />
        </>
      )}

      <GraphNodeDetailDialog
        nodeId={dialogNodeId}
        kbId={id as string}
        onClose={() => setDialogNodeId(null)}
        onPaperClick={(paperId) => {
          setDialogNodeId(null);
          router.push(`/papers/${paperId}`);
        }}
      />
    </AppShell>
  );
}