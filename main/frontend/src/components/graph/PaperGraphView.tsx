"use client";
import { useMemo } from "react";
import { ReactFlow, Background, Controls, Handle, Position } from "reactflow";
import "reactflow/dist/style.css";
import { layoutGraph } from "@/lib/graph-layout";

const NODE_COLORS: Record<string, string> = {
  PAPER: "#2563eb",
  TOPIC: "#7c3aed",
  METHOD: "#16a34a",
  TASK: "#ea580c",
  DATASET: "#db2777",
};

export type GraphNode = {
  id: number;
  label: string;
  nodeType?: string;
  paperId?: number;
};

export type GraphEdge = {
  id: number;
  source: number;
  target: number;
  edgeType: string;
  weight: number;
};

function nodeStyle(nodeType: string | undefined, radius: number, selected: boolean): React.CSSProperties {
  const color = NODE_COLORS[nodeType ?? "PAPER"] ?? NODE_COLORS.PAPER;
  return {
    background: color,
    color: "#ffffff",
    width: radius * 2,
    height: radius * 2,
    borderRadius: "50%",
    fontSize: Math.max(8, Math.min(12, radius / 2.5)),
    border: "1px solid rgba(255,255,255,.75)",
    boxShadow: selected ? "0 0 0 3px #fff, 0 0 0 5px #7c3aed" : "0 0 0 1px rgba(31,78,74,.2)",
    textAlign: "center" as const,
    display: "flex",
    alignItems: "center",
    justifyContent: "center",
    overflow: "hidden",
    padding: 4,
  };
}

function FlowNode({ data }: { data: { label: string; nodeType: string; radius: number; selected: boolean } }) {
  return (
    <div title={data.label} style={nodeStyle(data.nodeType, data.radius, data.selected)}>
      <Handle type="target" position={Position.Top} style={{ opacity: 0 }} />
      <span className="line-clamp-2">{data.label}</span>
      <Handle type="source" position={Position.Bottom} style={{ opacity: 0 }} />
    </div>
  );
}

const nodeTypes = { paperNode: FlowNode };

type PositionedNode = {
  id: string;
  type: "paperNode";
  data: { label: string; nodeType: string; radius: number; selected: boolean };
  position: { x: number; y: number };
};

export function PaperGraphView({
  nodes,
  edges,
  onNodeClick,
  selectedNodeId,
}: {
  nodes: GraphNode[];
  edges: GraphEdge[];
  onNodeClick: (nodeId: number, nodeType?: string) => void;
  selectedNodeId?: number | null;
}) {
  const flowNodes: PositionedNode[] = useMemo(() => layoutGraph(nodes, edges).map((node) => ({
    id: String(node.id),
    type: "paperNode",
    data: { label: node.label, nodeType: node.nodeType ?? "PAPER", radius: node.radius, selected: node.id === selectedNodeId },
    position: node.position,
  })), [nodes, edges, selectedNodeId]);
  const flowEdges = useMemo(
    () =>
      edges.map((e) => ({
        id: String(e.id),
        source: String(e.source),
        target: String(e.target),
        label: e.edgeType,
        animated: false,
        style: { stroke: "#b8d4d1", strokeWidth: Math.max(1, Math.min(3, e.weight * 2)) },
      })),
    [edges]
  );
  return (
    <div
      data-testid="paper-graph-view"
      style={{ height: "100%", width: "100%" }}
    >
      <ReactFlow
        nodes={flowNodes}
        edges={flowEdges}
        nodeTypes={nodeTypes}
        onNodeClick={(_, node) => onNodeClick(Number(node.id), (node.data as { nodeType?: string }).nodeType)}
        fitView
        minZoom={0.35}
        maxZoom={2}
        fitViewOptions={{ padding: 0.25, maxZoom: 1.1, minZoom: 0.35 }}
      >
        <Background />
        <Controls />
      </ReactFlow>
    </div>
  );
}

export function nodeColorFor(nodeType: string | undefined): string {
  return NODE_COLORS[nodeType ?? "PAPER"] ?? NODE_COLORS.PAPER;
}
