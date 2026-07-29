"use client";

import { useEffect, useState } from "react";
import { useParams, useRouter } from "next/navigation";
import { AppShell } from "@/components/app/AppShell";
import { PaperGraphView } from "@/components/graph/PaperGraphView";
import { apiClient } from "@/lib/api";

type GraphNode = { id: number; label: string; paperId?: number };
type GraphEdge = { id: number; source: number; target: number; edgeType: string; weight: number };

export default function KnowledgeBaseGraphPage() {
  const params = useParams<{ id: string }>();
  const id = params.id;
  const router = useRouter();
  const [data, setData] = useState<{ nodes: GraphNode[]; edges: GraphEdge[]; generated: boolean } | null>(null);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    apiClient
      .getPaperRelationGraph(id as string)
      .then((response) => setData(response))
      .catch((err: unknown) => {
        const code = err && typeof err === "object" && "code" in err ? String((err as { code: unknown }).code) : "GRAPH_LOAD_FAILED";
        setError(code);
      });
  }, [id]);

  if (error) {
    return (
      <AppShell title="关系图" eyebrow={"KB " + id}>
        <p className="error-text">加载关系图失败：{error}</p>
      </AppShell>
    );
  }
  if (!data) {
    return (
      <AppShell title="关系图" eyebrow={"KB " + id}>
        <p>加载关系图中…</p>
      </AppShell>
    );
  }
  return (
    <AppShell title="关系图" eyebrow={"KB " + id}>
      <p>
        {data.nodes.length === 0
          ? "该知识库暂无可用关系图（论文结构化卡片为空）。"
          : data.edges.length === 0
          ? `共 ${data.nodes.length} 个论文节点 / 0 条关系边（论文结构化卡片为空，无法派生关系）`
          : `共 ${data.nodes.length} 个论文节点 / ${data.edges.length} 条关系边${data.generated ? "（首次生成）" : "（缓存）"}`}
      </p>
      <PaperGraphView
        nodes={data.nodes}
        edges={data.edges}
        onNodeClick={(nodeId) => {
          const node = data.nodes.find((n) => n.id === nodeId);
          if (node && node.paperId) {
            router.push(`/papers/${node.paperId}`);
          }
        }}
      />
    </AppShell>
  );
}
