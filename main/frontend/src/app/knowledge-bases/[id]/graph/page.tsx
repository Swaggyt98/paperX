"use client";

import { useCallback, useEffect, useState } from "react";
import { useParams, useRouter } from "next/navigation";
import { PaperGraphView, GraphNode, GraphEdge } from "@/components/graph/PaperGraphView";
import { GraphNodeDetailDialog } from "@/components/graph/GraphNodeDetailDialog";
import { apiClient } from "@/lib/api";

type GraphKind = "paper-relations" | "topic-clusters" | "method-task-dataset";

const TABS: { id: GraphKind; label: string }[] = [
  { id: "paper-relations", label: "论文关系图" },
  { id: "topic-clusters", label: "主题聚类" },
  { id: "method-task-dataset", label: "方法/任务/数据集" },
];

const LEGEND = [
  { label: "论文", color: "#3b82f6" },
  { label: "主题", color: "#a855f7" },
  { label: "方法", color: "#10b981" },
  { label: "任务", color: "#f59e0b" },
  { label: "数据集", color: "#ec4899" },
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
  const [selectedNodeId, setSelectedNodeId] = useState<number | null>(null);

  const loadGraph = useCallback(async (k: GraphKind) => {
    setLoading(true); setError(null); setData(null);
    try {
      const fetch = k === "paper-relations"
        ? apiClient.getPaperRelationGraph(id as string)
        : k === "topic-clusters" ? apiClient.getTopicClusterGraph(id as string)
        : apiClient.getMethodTaskDatasetGraph(id as string);
      const response = await fetch;
      const nodes = response.nodes.map((n) => ({ id: n.id, label: n.label, nodeType: n.nodeType, paperId: n.paperId ?? undefined }));
      setData({
        nodes,
        edges: response.edges.map((e) => ({ id: e.id, source: e.sourceId, target: e.targetId, edgeType: e.edgeType, weight: e.weight })),
        generated: response.generated,
      });
      setSelectedNodeId(nodes[0]?.id ?? null);
    } catch (err: unknown) {
      setError(err && typeof err === "object" && "code" in err ? String((err as { code: unknown }).code) : "GRAPH_LOAD_FAILED");
    } finally { setLoading(false); }
  }, [id]);

  useEffect(() => { loadGraph(kind).catch(() => undefined); }, [kind, loadGraph]);
  const selectedNode = data?.nodes.find((node) => node.id === selectedNodeId) ?? null;

  return (
    <div className="flex flex-1 flex-col min-h-0 bg-[var(--color-graph-bg)]">
      {/* Toolbar */}
      <div className="flex h-16 items-center gap-6 border-b border-border bg-bg px-6">
        <h1 className="font-serif text-xl font-semibold text-[#003c2f]">知识库 {id} · 关系图</h1>
        <div className="flex gap-[18px]">
          {TABS.map((tab) => (
            <button
              key={tab.id} type="button"
              onClick={() => setKind(tab.id)}
              className={"text-[13px] font-medium py-1.5 border-b-2 transition-colors " + (kind === tab.id ? "border-brand text-text" : "border-transparent text-text-muted hover:text-text")}
            >{tab.label}</button>
          ))}
        </div>
        <div className="flex gap-3.5 text-[11px] text-text-muted">
          {LEGEND.map((l) => (
            <span key={l.label} className="flex items-center gap-1.5"><span className="h-2 w-2 rounded-full" style={{background:l.color}}/>{l.label}</span>
          ))}
        </div>
        <div className="ml-auto flex gap-3.5 text-xs text-text-muted">
          {data ? <><span><b className="font-semibold text-text">{data.nodes.length}</b> 节点</span><span><b className="font-semibold text-text">{data.edges.length}</b> 边</span></> : null}
        </div>
      </div>

      {/* Error / Loading */}
      {error && <p className="px-6 py-2 text-sm text-danger">加载关系图失败：{error}</p>}
      {loading && <p className="px-6 py-2 text-sm text-text-muted">加载关系图中…</p>}

      {/* Body: canvas + detail panel */}
      <div className="flex flex-1 min-h-0">
        {/* Canvas area */}
        <div className="relative flex-1 overflow-hidden bg-[radial-gradient(circle_at_50%_50%,#fff_0%,var(--color-graph-bg)_70%)]">
          {data && (
            <>
              <p className="absolute left-6 top-4 text-xs text-text-muted">
                {data.nodes.length === 0 ? "该知识库暂无可用节点（论文结构化卡片为空或数量不足）。"
                  : data.edges.length === 0 ? `共 ${data.nodes.length} 个节点 / 0 条边（论文结构化卡片为空，无法派生关系）`
                  : `共 ${data.nodes.length} 个节点 / ${data.edges.length} 条边${data.generated ? "（首次生成）" : "（缓存）"}`}
              </p>
              <PaperGraphView nodes={data.nodes} edges={data.edges} selectedNodeId={selectedNodeId}
                onNodeClick={(nodeId, nodeType) => {
                  setSelectedNodeId(nodeId);
                  setDialogNodeId(nodeId);
                }}
              />
            </>
          )}
        </div>

        {/* Right detail panel */}
        <aside className="w-80 shrink-0 overflow-y-auto border-l border-border bg-bg p-5">
          <h3 className="font-serif text-lg font-semibold text-[#003c2f] mb-1">{selectedNode?.label ?? "节点详情"}</h3>
          <p className="text-xs text-text-muted mb-5">{selectedNode ? `${selectedNode.nodeType ?? "PAPER"} 节点` : "点击图谱节点查看详情"}</p>
          {selectedNode ? <button type="button" onClick={() => setDialogNodeId(selectedNode.id)} className="mb-5 w-full rounded-md border border-brand px-3 py-2 text-sm text-brand hover:bg-brand-soft">查看关联论文与段落</button> : null}
          <div>
            <p className="text-[11px] font-semibold uppercase tracking-[0.04em] text-text-muted mb-2">图例说明</p>
            <div className="rounded-md bg-bg-subtle p-3 text-xs leading-relaxed text-text-muted">
              {LEGEND.map((l) => (
                <div key={l.label} className="flex items-center gap-2 py-1"><span className="h-2 w-2 rounded-full" style={{background:l.color}}/>{l.label} 节点</div>
              ))}
            </div>
          </div>
        </aside>
      </div>

      <GraphNodeDetailDialog nodeId={dialogNodeId} kbId={id as string}
        onClose={() => setDialogNodeId(null)}
        onPaperClick={(paperId) => { setDialogNodeId(null); router.push(`/papers/${paperId}`); }}
      />
    </div>
  );
}
